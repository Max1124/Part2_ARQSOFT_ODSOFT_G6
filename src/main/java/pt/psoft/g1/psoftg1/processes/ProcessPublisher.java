package pt.psoft.g1.psoftg1.processes;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;

/**
 * Sends commands and replies through RabbitMQ. A lost message is not a problem: the orchestrator repeats the command until
 * it has the reply. For the same reason a message expires, so a stopped service does not find hundreds of repeated ones.
 */
@Service @Profile("domains") @CommandSide
public class ProcessPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(ProcessPublisher.class);
    private static final String EXPIRATION_MS = "15000";
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;
    public ProcessPublisher(RabbitTemplate rabbit, ObjectMapper json) { this.rabbit = rabbit; this.json = json; }

    public void command(String service, ProcessCommand command) { send(ProcessMessaging.commands(service), command); }
    public void reply(String service, ProcessReply reply) { send(ProcessMessaging.replies(service), reply); }

    private void send(String routingKey, Object body) {
        try {
            var properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            properties.setExpiration(EXPIRATION_MS);
            rabbit.send(ProcessMessaging.EXCHANGE, routingKey, new Message(json.writeValueAsBytes(body), properties));
        } catch (AmqpException ex) { LOG.warn("Message {} not sent, it will be repeated: {}", routingKey, ex.getClass().getSimpleName()); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Cannot serialize a process message", ex); }
    }
}
