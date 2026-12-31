package pt.psoft.g1.psoftg1.losssaga;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;

@Service @Profile("domains & (lending | books | readers)") @CommandSide
public class SagaReceiver {
    private final ObjectMapper json;
    private final List<SagaParticipant> participants;
    public SagaReceiver(ObjectMapper json, List<SagaParticipant> participants) { this.json = json; this.participants = participants; }

    @RabbitListener(queues = "lms.${domain.name}.saga.v1", concurrency = "1")
    public void receive(Message message) {
        SagaEvent event;
        try { event = json.readValue(message.getBody(), SagaEvent.class); }
        catch (java.io.IOException ex) { throw new AmqpRejectAndDontRequeueException("Invalid saga event", ex); }
        if (!event.valid()) throw new AmqpRejectAndDontRequeueException("Invalid saga event contract");
        participants.stream().filter(p -> p.handles(event.type())).forEach(p -> p.on(event));
    }
}
