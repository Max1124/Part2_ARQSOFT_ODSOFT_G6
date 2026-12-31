package pt.psoft.g1.psoftg1.genreconsolidation;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.*;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.processes.*;

/**
 * P2-FR1, in GenresC: joins a redundant genre (source) to another one (target). It has the rules, says which services take
 * part, and deletes the source at the end. ProcessEngine runs it.
 */
@Service @Profile("genres & domains") @CommandSide
public class GenreConsolidation implements ProcessDefinition {
    public static final String TYPE = "genre-consolidation";
    /** The names are only to show. The services use the numbers, which do not change if a genre is renamed. */
    public record Data(long sourceId, String source, long targetId, String target) {}

    private final ProcessEngine engine;
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final GenreRepository genres;
    private final DomainSnapshots snapshots;
    private final DomainJournal journal;
    private final EntityManager entities;
    private final JdbcTemplate db;
    public GenreConsolidation(ProcessEngine engine, DomainContext context, TransactionTemplate transactions, GenreRepository genres,
                              DomainSnapshots snapshots, DomainJournal journal, EntityManager entities, JdbcTemplate db) {
        this.engine = engine; this.context = context; this.transactions = transactions; this.genres = genres;
        this.snapshots = snapshots; this.journal = journal; this.entities = entities; this.db = db;
    }

    /** Checks the rules and starts. From this moment the source is closed: no book or reader can choose it. */
    public String start(String sourceName, String targetName) {
        if (targetName == null || targetName.isBlank()) throw new IllegalArgumentException("The target genre is required");
        String processId = transactions.execute(status -> {
            context.lock();
            Genre source = find(sourceName);
            Genre target = find(targetName.strip());
            long sourceId = snapshots.id(source), targetId = snapshots.id(target);
            if (sourceId == targetId) throw new IllegalArgumentException("A genre cannot be consolidated into itself");
            if (involved(sourceId) || involved(targetId)) throw new ConflictException("One of the genres is already being consolidated");
            return engine.create(TYPE, source.getGenre(), new Data(sourceId, source.getGenre(), targetId, target.getGenre())).getId();
        });
        engine.advance(processId);
        return processId;
    }

    private Genre find(String name) {
        return genres.findByString(name).orElseThrow(() -> new NotFoundException("Genre not found: " + name));
    }

    @Override public String type() { return TYPE; }

    @Override public List<Step> steps() {
        return List.of(new Step("books", ChangeBooksGenreStep.COMMAND), new Step("readers", ChangeReadersInterestStep.COMMAND));
    }

    /**
     * Books and Readers already changed their data. The source is deleted only when the copies of Genres also show it,
     * because the events with those changes can still be arriving.
     */
    @Override public boolean finish(ProcessInstance process) {
        long sourceId = engine.data(process).path("sourceId").asLong();
        Genre source = entities.find(Genre.class, sourceId);
        if (source == null) return true;
        if (genres.isUsedByBooks(source) || genres.isUsedByReaders(source)) return false;
        db.update("delete from genre_reference where genre_id=?", sourceId);
        genres.delete(source);
        entities.flush();
        journal.record("genre", sourceId, true);
        return true;
    }

    /** True while the genre is the one that will disappear. */
    public boolean closed(long genreId) {
        return engine.active(TYPE).stream().anyMatch(p -> engine.data(p).path("sourceId").asLong() == genreId);
    }

    /** True while the genre is the source or the target of a consolidation. */
    public boolean involved(long genreId) {
        return closed(genreId) || engine.active(TYPE).stream().anyMatch(p -> engine.data(p).path("targetId").asLong() == genreId);
    }
}
