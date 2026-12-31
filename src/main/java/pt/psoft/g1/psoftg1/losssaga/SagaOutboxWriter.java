package pt.psoft.g1.psoftg1.losssaga;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.domains.CommandSide;

/** Appends saga events to the outbox. Must be called inside the transaction that changes the state. */
@Component @Profile("domains") @CommandSide
public class SagaOutboxWriter {
    private final SagaOutboxRepository outbox;
    private final ObjectMapper json;
    private final Clock clock;
    public SagaOutboxWriter(SagaOutboxRepository outbox, ObjectMapper json, Clock clock) {
        this.outbox = outbox; this.json = json; this.clock = clock;
    }
    public SagaEvent append(String type, String sagaId, String lendingNumber, String isbn, String readerNumber, String reason) {
        var now = Instant.now(clock);
        var event = new SagaEvent(1, UUID.randomUUID().toString(), type, sagaId, lendingNumber, isbn, readerNumber, reason, now.toString());
        try { outbox.save(new SagaOutbox(event, json.writeValueAsString(event), now)); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Cannot serialize saga event", ex); }
        return event;
    }
}
