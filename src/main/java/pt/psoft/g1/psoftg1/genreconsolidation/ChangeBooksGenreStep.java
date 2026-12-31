package pt.psoft.g1.psoftg1.genreconsolidation;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.processes.ProcessStep;

/** Step of BooksC: moves the books of the source genre to the target. Each changed book is published as an event. */
@Service @Profile("books & domains") @CommandSide
public class ChangeBooksGenreStep implements ProcessStep {
    public static final String COMMAND = "ChangeBooksGenre";
    private final EntityManager entities;
    private final ChangedBookOrReaderRepository items;
    private final DomainSnapshots snapshots;
    private final DomainJournal journal;
    public ChangeBooksGenreStep(EntityManager entities, ChangedBookOrReaderRepository items, DomainSnapshots snapshots, DomainJournal journal) {
        this.entities = entities; this.items = items; this.snapshots = snapshots; this.journal = journal;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        Genre target = entities.find(Genre.class, data.path("targetId").asLong());
        if (target == null) throw new NotReady("The target genre has not reached Books yet");
        var books = entities.createQuery("select b from Book b where b.genre.pk = :source", Book.class)
                .setParameter("source", data.path("sourceId").asLong()).getResultList();
        move(books, target);
        for (var book : books) items.save(new ChangedBookOrReader(processId, snapshots.id(book), false));
        return books.size();
    }

    @Override public void undo(String processId, JsonNode data) {
        Genre source = entities.find(Genre.class, data.path("sourceId").asLong());
        var moved = items.findByProcessId(processId);
        var books = new ArrayList<Book>();
        for (var item : moved) {
            // If somebody gave the book another genre meanwhile, that choice is kept.
            books.addAll(entities.createQuery("select b from Book b where b.pk = :id and b.genre.pk = :target", Book.class)
                    .setParameter("id", item.getItemId()).setParameter("target", data.path("targetId").asLong()).getResultList());
        }
        move(books, source);
        items.deleteAll(moved);
    }

    private void move(List<Book> books, Genre genre) {
        for (var book : books) book.reclassify(genre);
        entities.flush();
        for (var book : books) journal.changed(book);
    }
}
