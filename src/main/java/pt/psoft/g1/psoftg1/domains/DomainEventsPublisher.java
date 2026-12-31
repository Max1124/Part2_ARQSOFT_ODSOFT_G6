package pt.psoft.g1.psoftg1.domains;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Profile("domains") @CommandSide
public class DomainEventsPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(DomainEventsPublisher.class);
    private final RabbitTemplate rabbit;
    private final DomainOutboxRepository outbox;
    public DomainEventsPublisher(RabbitTemplate rabbit, DomainOutboxRepository outbox) { this.rabbit = rabbit; this.outbox = outbox; }
    @Scheduled(fixedDelayString = "${lms.events.publish-ms:250}", initialDelay = 5000) @Transactional
    public void publish() {
        for (var entry : outbox.findTop50ByPublishedFalseOrderByRevisionAsc()) {
            try {
                var properties = new MessageProperties();
                properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                properties.setMessageId(entry.getId());
                properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                var correlation = new CorrelationData(UUID.randomUUID().toString());
                rabbit.send(DomainMessaging.EXCHANGE, entry.getRoutingKey(),
                        new Message(entry.getPayload().getBytes(StandardCharsets.UTF_8), properties), correlation);
                var confirmation = correlation.getFuture().get(5, TimeUnit.SECONDS);
                if (!confirmation.isAck() || correlation.getReturned() != null) throw new IllegalStateException("Event was not routed and confirmed");
                entry.confirmed();
            } catch (InterruptedException ex) { Thread.currentThread().interrupt(); return; }
            catch (Exception ex) { LOG.warn("Domain event retained for retry: {}", ex.getClass().getSimpleName()); return; }
        }
    }
}
