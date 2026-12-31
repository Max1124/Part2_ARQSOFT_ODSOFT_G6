package pt.psoft.g1.psoftg1.genreconsolidation;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.processes.ProcessStep;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;

/** Step of ReadersC: in the interests of each reader, replaces the source genre with the target, without repeating it. */
@Service @Profile("readers & domains") @CommandSide
public class ChangeReadersInterestStep implements ProcessStep {
    public static final String COMMAND = "ChangeReadersInterest";
    private static final String WITH_INTEREST = "select r from ReaderDetails r join r.interestList g where g.pk = :genre";
    private final EntityManager entities;
    private final ChangedBookOrReaderRepository items;
    private final DomainSnapshots snapshots;
    private final DomainJournal journal;
    public ChangeReadersInterestStep(EntityManager entities, ChangedBookOrReaderRepository items, DomainSnapshots snapshots, DomainJournal journal) {
        this.entities = entities; this.items = items; this.snapshots = snapshots; this.journal = journal;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        Genre target = entities.find(Genre.class, data.path("targetId").asLong());
        if (target == null) throw new NotReady("The target genre has not reached Readers yet");
        Genre source = entities.find(Genre.class, data.path("sourceId").asLong());
        var readers = entities.createQuery(WITH_INTEREST, ReaderDetails.class)
                .setParameter("genre", data.path("sourceId").asLong()).getResultList();
        for (var reader : readers) {
            boolean hadTarget = reader.replaceInterest(source, target);
            items.save(new ChangedBookOrReader(processId, snapshots.id(reader), hadTarget));
        }
        entities.flush();
        for (var reader : readers) journal.changed(reader);
        return readers.size();
    }

    @Override public void undo(String processId, JsonNode data) {
        Genre source = entities.find(Genre.class, data.path("sourceId").asLong());
        Genre target = entities.find(Genre.class, data.path("targetId").asLong());
        var moved = items.findByProcessId(processId);
        var restored = new ArrayList<ReaderDetails>();
        for (var item : moved) {
            // If the reader removed the interest meanwhile, that choice is kept.
            for (var reader : entities.createQuery(WITH_INTEREST + " and r.pk = :id", ReaderDetails.class)
                    .setParameter("genre", data.path("targetId").asLong()).setParameter("id", item.getItemId()).getResultList()) {
                reader.restoreInterest(source, target, item.isHadTarget());
                restored.add(reader);
            }
        }
        entities.flush();
        for (var reader : restored) journal.changed(reader);
        items.deleteAll(moved);
    }
}
