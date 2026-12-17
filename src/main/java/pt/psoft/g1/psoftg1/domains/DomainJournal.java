package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component @Profile("domains")
public class DomainJournal {
    private final DomainContext context;
    private final DomainSnapshots snapshots;
    private final DomainOutboxRepository outbox;
    private final ObjectMapper json;
    public DomainJournal(DomainContext context, DomainSnapshots snapshots, DomainOutboxRepository outbox, ObjectMapper json) {
        this.context = context; this.snapshots = snapshots; this.outbox = outbox; this.json = json;
    }
    public void changed(Object entity) {
        String kind = snapshots.kind(entity);
        record(kind, snapshots.id(entity), false);
    }
    public void record(String kind, long id, boolean deleted) {
        if (!snapshots.mapping(kind).owner().equals(context.name())) throw new IllegalStateException("Only the owner may publish an aggregate");
        var event = new DomainEvent(1, UUID.randomUUID().toString(), context.name(), kind, id,
                context.nextRevision(), deleted, deleted ? json.createObjectNode() : snapshots.read(kind, id));
        try { outbox.save(new DomainOutbox(event, json.writeValueAsString(event))); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Cannot serialize domain event", ex); }
    }
}
