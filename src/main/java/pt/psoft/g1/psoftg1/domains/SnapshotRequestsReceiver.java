package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** C sends the last event of each of its aggregates, only to the queue of the Q that asked, and then says that it finished. */
@Service @Profile("domains") @CommandSide
public class SnapshotRequestsReceiver {
    public static final String COMPLETE = "snapshot-complete";
    private static final Logger LOG = LoggerFactory.getLogger(SnapshotRequestsReceiver.class);
    private static final int BATCH = 200;
    private final RabbitTemplate rabbit;
    private final DomainContext context;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public SnapshotRequestsReceiver(RabbitTemplate rabbit, DomainContext context, JdbcTemplate db, ObjectMapper json) {
        this.rabbit = rabbit; this.context = context; this.db = db; this.json = json;
    }
    @RabbitListener(queues = "lms.${domain.name}.snapshots.v1", concurrency = "1")
    public void receive(Message request) {
        String queue = new String(request.getBody(), StandardCharsets.UTF_8);
        if (!queue.matches("lms\\.[a-z]+\\.query\\.[A-Za-z0-9-]+\\.v1")) { LOG.warn("Snapshot request ignored: invalid queue"); return; }
        try {
            var events = latestEvents();
            var confirmations = new ArrayList<CorrelationData>();
            for (String id : events) {
                confirmations.add(send(queue, db.queryForObject("select payload from domain_outbox where id=?", String.class, id), null));
                if (confirmations.size() == BATCH) confirm(confirmations);
            }
            confirmations.add(send(queue, context.name(), COMPLETE));
            confirm(confirmations);
            LOG.info("Snapshot of {} aggregates sent to {}", events.size(), queue);
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        // Not a dead letter: the Q asks again until it receives everything, and repeated events have no second effect.
        catch (Exception ex) { LOG.warn("Snapshot for {} not completed: {}", queue, ex.getClass().getSimpleName()); }
    }
    private Collection<String> latestEvents() {
        var latest = new LinkedHashMap<String, String>();
        db.query("select id,payload from domain_outbox order by revision", rows -> {
            try {
                var event = json.readTree(rows.getString("payload"));
                String aggregate = event.path("kind").asText() + ":" + event.path("aggregateId").asLong();
                latest.remove(aggregate);
                latest.put(aggregate, rows.getString("id"));
            } catch (JsonProcessingException ex) { throw new IllegalStateException("Stored event cannot be decoded", ex); }
        });
        return latest.values();
    }
    private CorrelationData send(String queue, String body, String type) {
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setType(type);
        var correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbit.send("", queue, new Message(body.getBytes(StandardCharsets.UTF_8), properties), correlation);
        return correlation;
    }
    private void confirm(List<CorrelationData> sent) throws Exception {
        for (var correlation : sent) {
            if (!correlation.getFuture().get(10, TimeUnit.SECONDS).isAck() || correlation.getReturned() != null) {
                throw new IllegalStateException("Snapshot was not routed and confirmed");
            }
        }
        sent.clear();
    }
}
