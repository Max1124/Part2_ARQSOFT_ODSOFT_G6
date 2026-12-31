package pt.psoft.g1.psoftg1.losssaga;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes pending saga outbox rows. Rows survive restarts, so unsent messages are re-sent after startup.
 * Only the event that starts a saga is abandoned after {@code lms.saga.max-attempts}; compensation events retry forever,
 * because a lost compensation would leave Books and Readers inconsistent.
 */
@Service @Profile("domains") @CommandSide
public class SagaRelayer {
    private static final Logger LOG = LoggerFactory.getLogger(SagaRelayer.class);
    private final RabbitTemplate rabbit;
    private final SagaOutboxRepository outbox;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final ObjectProvider<SagaPublishListener> listener;
    private final int maxAttempts;
    private final long retryDelayMs;
    private final long confirmTimeoutMs;

    public SagaRelayer(RabbitTemplate rabbit, SagaOutboxRepository outbox, ObjectMapper json, TransactionTemplate transactions,
                       Clock clock, ObjectProvider<SagaPublishListener> listener,
                       @Value("${lms.saga.max-attempts:5}") int maxAttempts,
                       @Value("${lms.saga.retry-delay-ms:2000}") long retryDelayMs,
                       @Value("${lms.saga.confirm-timeout-ms:5000}") long confirmTimeoutMs) {
        this.rabbit = rabbit; this.outbox = outbox; this.json = json; this.transactions = transactions; this.clock = clock;
        this.listener = listener; this.maxAttempts = maxAttempts; this.retryDelayMs = retryDelayMs; this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Scheduled(fixedDelayString = "${lms.saga.relay-interval-ms:500}", initialDelay = 5000)
    public void publish() {
        var due = outbox.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(SagaOutbox.PENDING, Instant.now(clock));
        for (var entry : due) {
            try {
                send(entry);
                transactions.executeWithoutResult(s -> outbox.findById(entry.getId()).orElseThrow().confirmed());
            } catch (InterruptedException ex) { Thread.currentThread().interrupt(); return; }
            catch (Exception ex) {
                LOG.warn("Saga event {} retained for retry: {}", entry.getType(), ex.getClass().getSimpleName());
                failed(entry);
                return;
            }
        }
    }

    private void failed(SagaOutbox entry) {
        boolean[] abandon = {false};
        transactions.executeWithoutResult(s -> {
            var row = outbox.findById(entry.getId()).orElseThrow();
            row.failed(Instant.now(clock).plus(Duration.ofMillis(retryDelayMs)));
            if (row.getType().equals(SagaEvent.LOAN_LOST_REPORTED) && row.getAttempts() >= maxAttempts) {
                row.abandoned();
                abandon[0] = true;
            }
        });
        if (abandon[0]) {
            LOG.error("Saga event {} abandoned after {} attempts; rolling the saga back", entry.getType(), maxAttempts);
            try {
                var event = json.readValue(entry.getPayload(), SagaEvent.class);
                listener.ifAvailable(l -> l.onAbandoned(event));
            } catch (java.io.IOException ex) { throw new IllegalStateException("Stored saga event cannot be decoded", ex); }
        }
    }

    private void send(SagaOutbox entry) throws Exception {
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setMessageId(entry.getEventId());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        var correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbit.send(SagaEvent.EXCHANGE, entry.getRoutingKey(),
                new Message(entry.getPayload().getBytes(StandardCharsets.UTF_8), properties), correlation);
        var confirmation = correlation.getFuture().get(confirmTimeoutMs, TimeUnit.MILLISECONDS);
        if (!confirmation.isAck() || correlation.getReturned() != null) throw new IllegalStateException("Saga event was not routed and confirmed");
    }
}
