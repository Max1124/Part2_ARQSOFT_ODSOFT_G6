package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service @Profile("domains")
public class GenreReferencesPublisher {
    public record Command(String owner, String aggregateKey, long sourceVersion, List<Long> genreIds) {}
    public record Reply(int status) {}
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;
    public GenreReferencesPublisher(RabbitTemplate rabbit, ObjectMapper json) { this.rabbit = rabbit; this.json = json; }
    public void reserve(String owner, String key, long version, List<Long> ids) {
        if (ids.isEmpty()) return;
        try {
            var properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setExpiration("30000");
            var response = rabbit.sendAndReceive("LMS.references", "genre.reserve.v1",
                    new Message(json.writeValueAsBytes(new Command(owner, key, version, ids)), properties));
            if (response == null) throw new ResponseStatusException(HttpStatusCode.valueOf(503), "Genres did not confirm the references; retry");
            var reply = json.readValue(response.getBody(), Reply.class);
            if (reply.status() != 200) throw new ResponseStatusException(HttpStatusCode.valueOf(reply.status()), "Genre is unavailable or has been deleted");
        } catch (org.springframework.amqp.AmqpException | java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatusCode.valueOf(503), "Genres service is unavailable; retry");
        }
    }
}
