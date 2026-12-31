package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service @Profile("genres & domains") @CommandSide
public class GenreReferencesReceiver {
    private final ObjectMapper json;
    private final DomainContext context;
    private final DomainSnapshots snapshots;
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final pt.psoft.g1.psoftg1.genreconsolidation.GenreConsolidation consolidation;
    public GenreReferencesReceiver(ObjectMapper json, DomainContext context, DomainSnapshots snapshots,
                                    JdbcTemplate db, TransactionTemplate transactions,
                                    pt.psoft.g1.psoftg1.genreconsolidation.GenreConsolidation consolidation) {
        this.json = json; this.context = context; this.snapshots = snapshots; this.db = db; this.transactions = transactions;
        this.consolidation = consolidation;
    }
    @RabbitListener(queues = "lms.genres.references.v1", concurrency = "1")
    public Message reserve(Message message) throws java.io.IOException {
        var command = json.readValue(message.getBody(), GenreReferencesPublisher.Command.class);
        int status = transactions.execute(tx -> {
            context.lock();
            if (!Set.of("books", "readers").contains(command.owner()) || command.aggregateKey() == null
                    || command.genreIds() == null) return 400;
            // A genre that is being joined to another one is closed: no book or reader can choose it.
            for (Long id : command.genreIds()) if (id == null || !snapshots.exists("genre", "pk", id) || consolidation.closed(id)) return 409;
            for (Long id : command.genreIds()) {
                String key = command.owner() + ":" + command.aggregateKey() + ":" + id;
                db.update("merge into genre_reference(id,owner,aggregate_key,genre_id,source_version) key(id) values(?,?,?,?,?)",
                        key, command.owner(), command.aggregateKey(), id, command.sourceVersion());
            }
            return 200;
        });
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(json.writeValueAsBytes(new GenreReferencesPublisher.Reply(status)), properties);
    }
}
