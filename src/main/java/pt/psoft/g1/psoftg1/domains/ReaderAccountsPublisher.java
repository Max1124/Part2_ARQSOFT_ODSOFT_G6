package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import pt.psoft.g1.psoftg1.readermanagement.services.*;
import pt.psoft.g1.psoftg1.usermanagement.model.Reader;
import pt.psoft.g1.psoftg1.usermanagement.model.User;

@Service @Profile("readers & domains") @CommandSide
public class ReaderAccountsPublisher implements ReaderAccountGateway {
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;
    private final DomainSnapshots snapshots;
    private final EntityManager entities;
    public ReaderAccountsPublisher(RabbitTemplate rabbit, ObjectMapper json, DomainSnapshots snapshots, EntityManager entities) {
        this.rabbit = rabbit; this.json = json; this.snapshots = snapshots; this.entities = entities;
    }
    @Override
    public Reader register(CreateReaderRequest request) {
        return (Reader) exchange(new AccountCommand(1, "register", null, request.getUsername(), request.getPassword(), request.getFullName(), null));
    }
    @Override
    public void update(long userId, UpdateReaderRequest request) {
        if (request.getUsername() == null && request.getPassword() == null && request.getFullName() == null) return;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt token)) {
            throw new ResponseStatusException(HttpStatusCode.valueOf(403), "Authenticated account required");
        }
        exchange(new AccountCommand(1, "update", userId, request.getUsername(), request.getPassword(), request.getFullName(), token.getTokenValue()));
    }
    private User exchange(AccountCommand command) {
        try {
            var properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setExpiration("30000");
            var message = rabbit.sendAndReceive("LMS.accounts", "reader.account.v1", new Message(json.writeValueAsBytes(command), properties));
            if (message == null) throw new ResponseStatusException(HttpStatusCode.valueOf(503), "Users service did not reply; retry registration");
            var reply = json.readValue(message.getBody(), AccountReply.class);
            if (reply.status() != 200) throw new ResponseStatusException(HttpStatusCode.valueOf(reply.status()), reply.error());
            long id = reply.account().path("user_id").asLong();
            snapshots.apply(new DomainEvent(1, UUID.randomUUID().toString(), "users", "user", id, 1, false, reply.account()));
            User local = entities.find(User.class, id);
            entities.refresh(local);
            return local;
        } catch (org.springframework.amqp.AmqpException | java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatusCode.valueOf(503), "Users service is unavailable; retry registration");
        }
    }
}
