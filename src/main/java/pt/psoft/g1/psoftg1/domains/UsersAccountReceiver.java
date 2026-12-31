package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Objects;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.usermanagement.model.*;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

@Service @Profile("users & domains") @CommandSide
public class UsersAccountReceiver {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtDecoder tokens;
    private final DomainContext context;
    private final DomainJournal journal;
    private final DomainSnapshots snapshots;
    private final TransactionTemplate transactions;
    private final jakarta.persistence.EntityManager entities;
    private final ObjectMapper json;
    public UsersAccountReceiver(UserRepository users, PasswordEncoder passwords, JwtDecoder tokens,
            DomainContext context, DomainJournal journal, DomainSnapshots snapshots, TransactionTemplate transactions,
            jakarta.persistence.EntityManager entities, ObjectMapper json) {
        this.users = users; this.passwords = passwords; this.tokens = tokens; this.context = context;
        this.journal = journal; this.snapshots = snapshots; this.transactions = transactions; this.entities = entities; this.json = json;
    }
    @RabbitListener(queues = "lms.users.accounts.v1", concurrency = "1")
    public Message receive(Message message) throws java.io.IOException {
        AccountReply reply;
        try {
            var command = json.readValue(message.getBody(), AccountCommand.class);
            reply = transactions.execute(status -> {
                context.lock();
                if (command.version() != 1) return new AccountReply(400, "Unsupported command version", null);
                User user;
                if (command.operation().equals("register")) {
                    var existing = users.findByUsername(command.username());
                    if (existing.isPresent()) {
                        user = existing.get();
                        if (!(user instanceof Reader) || !user.isEnabled() || command.password() == null
                                || !passwords.matches(command.password(), user.getPassword())) {
                            return new AccountReply(409, "Username already exists", null);
                        }
                    } else {
                        user = users.save(Reader.newReader(command.username(), command.password(), command.name()));
                        entities.flush();
                        journal.changed(user);
                    }
                } else if (command.operation().equals("update")) {
                    var actor = tokens.decode(command.actorToken());
                    String actorId = actor.getSubject().split(",", 2)[0];
                    if (!Objects.equals(actorId, String.valueOf(command.userId()))
                            && !actor.getClaimAsString("roles").contains("ADMIN")) return new AccountReply(403, "Account belongs to another user", null);
                    user = users.getById(command.userId());
                    if (command.username() != null) user.setUsername(command.username());
                    if (command.name() != null) user.setName(command.name());
                    if (command.password() != null) user.setPassword(command.password());
                    users.save(user);
                    entities.flush();
                    journal.changed(user);
                } else return new AccountReply(400, "Unknown account operation", null);
                return new AccountReply(200, null, snapshots.read("user", user.getId()));
            });
        } catch (org.springframework.security.oauth2.jwt.JwtException ex) {
            reply = new AccountReply(403, "Invalid account authorization", null);
        } catch (RuntimeException ex) {
            // Do not include request bodies or exception messages that could contain credentials.
            reply = new AccountReply(400, "Account data is invalid or conflicts with an existing account", null);
        }
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(json.writeValueAsBytes(reply), properties);
    }
}
