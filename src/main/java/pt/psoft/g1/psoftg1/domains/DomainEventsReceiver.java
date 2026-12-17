package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Acknowledge only after the durable inbox commit. Dependent events may wait for prerequisites. */
@Service @Profile("domains")
public class DomainEventsReceiver {
    private final ObjectMapper json;
    private final DomainInboxRepository inbox;
    private final DomainSnapshots snapshots;
    public DomainEventsReceiver(ObjectMapper json, DomainInboxRepository inbox, DomainSnapshots snapshots) {
        this.json = json; this.inbox = inbox; this.snapshots = snapshots;
    }
    @RabbitListener(queues = "lms.${domain.name}.events.v1", concurrency = "1") @Transactional
    public void receive(Message message) {
        try {
            var event = json.readValue(message.getBody(), DomainEvent.class);
            snapshots.validate(event);
            if (!inbox.existsById(event.eventId())) inbox.save(new DomainInbox(event.eventId(), new String(message.getBody(), StandardCharsets.UTF_8)));
        } catch (java.io.IOException | IllegalArgumentException ex) {
            throw new AmqpRejectAndDontRequeueException("Invalid domain event contract", ex);
        }
    }
}
