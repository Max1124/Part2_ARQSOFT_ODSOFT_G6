package pt.psoft.g1.psoftg1.domains;

import java.nio.charset.StandardCharsets;
import org.slf4j.*;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * A new Q starts empty and the old events are gone from RabbitMQ, so it asks the C of every service for them.
 * Its queue already exists at this point: an event published meanwhile waits there, and the revision decides which is newer.
 */
@Service @Profile("domains") @QuerySide
public class SnapshotRequestsPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(SnapshotRequestsPublisher.class);
    private final RabbitTemplate rabbit;
    private final DomainContext context;
    private final DomainSnapshotStateRepository received;
    public SnapshotRequestsPublisher(RabbitTemplate rabbit, DomainContext context, DomainSnapshotStateRepository received) {
        this.rabbit = rabbit; this.context = context; this.received = received;
    }
    /** Repeated until every C answers, because a C can still be starting. */
    @Scheduled(fixedDelayString = "${lms.snapshots.retry-ms:15000}", initialDelay = 3000)
    public void request() {
        for (String owner : DomainContext.SERVICES) {
            if (received.existsById(owner)) continue;
            try {
                rabbit.send(DomainMessaging.SNAPSHOTS, owner,
                        new Message(context.eventsQueue().getBytes(StandardCharsets.UTF_8), new MessageProperties()));
            } catch (AmqpException ex) { LOG.warn("History of {} not requested yet: {}", owner, ex.getClass().getSimpleName()); return; }
        }
    }
}
