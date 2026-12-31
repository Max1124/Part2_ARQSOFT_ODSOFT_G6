package pt.psoft.g1.psoftg1.genreconsolidation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.*;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.*;
import java.util.stream.Stream;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.*;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.processes.*;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.usermanagement.model.Reader;

/** P2-FR1 with real rules, entities and H2: what each of the three services does and undoes. Only RabbitMQ is a double. */
@DataJpaTest @Import(pt.psoft.g1.psoftg1.configuration.JpaConfig.class)
class GenreConsolidationIT {
    @Autowired private EntityManager entities;
    @Autowired private JdbcTemplate db;
    @Autowired private PlatformTransactionManager manager;
    @Autowired private GenreRepository genres;
    @Autowired private ProcessInstanceRepository processes;
    @Autowired private ChangedBookOrReaderRepository items;
    @Autowired private DomainOutboxRepository outbox;
    private final ObjectMapper json = new ObjectMapper();
    private final ProcessPublisher publisher = mock(ProcessPublisher.class);
    private DomainSnapshots snapshots;
    private ProcessEngine engine;
    private GenreConsolidation consolidation;
    private ChangeBooksGenreStep books;
    private ChangeReadersInterestStep readers;
    private Genre sciFi, ficcao, history;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists (select 1 from domain_sequence)");
        snapshots = new DomainSnapshots(db, json, entities);
        ObjectProvider<ProcessDefinition> definitions = mock(ObjectProvider.class);
        when(definitions.stream()).thenAnswer(call -> Stream.of(consolidation));
        var genresContext = new DomainContext("genres", "command", "1", db);
        engine = new ProcessEngine(genresContext, new TransactionTemplate(manager), processes, publisher, definitions, entities, json,
                Clock.systemUTC(), 30, 5000, 0);
        consolidation = new GenreConsolidation(engine, genresContext, new TransactionTemplate(manager), genres, snapshots,
                journal("genres"), entities, db);
        books = new ChangeBooksGenreStep(entities, items, snapshots, journal("books"));
        readers = new ChangeReadersInterestStep(entities, items, snapshots, journal("readers"));
        sciFi = genres.save(new Genre("Sci-Fi"));
        ficcao = genres.save(new Genre("Ficção Científica"));
        history = genres.save(new Genre("History"));
        entities.flush();
    }
    private DomainJournal journal(String service) {
        return new DomainJournal(new DomainContext(service, "command", "1", db), snapshots, outbox, json);
    }
    private JsonNode data() {
        return json.valueToTree(new GenreConsolidation.Data(snapshots.id(sciFi), "Sci-Fi", snapshots.id(ficcao), "Ficção Científica"));
    }
    private Book book(String isbn, Genre genre) {
        var author = new Author("Isaac Asimov", "Writer.", null);
        entities.persist(author);
        var book = new Book(isbn, "Title", "Description.", genre, new ArrayList<>(List.of(author)), null);
        entities.persist(book); entities.flush();
        return book;
    }
    private ReaderDetails reader(int number, Genre... interests) {
        var user = Reader.newReader("reader" + number + "@example.com", "ReaderLocal!123", "Test Reader");
        entities.persist(user);
        var reader = new ReaderDetails(number, user, "2000-01-01", "912345678", true, false, false, null, new ArrayList<>(List.of(interests)));
        entities.persist(reader); entities.flush();
        return reader;
    }
    private static Set<String> names(ReaderDetails reader) {
        var names = new TreeSet<String>();
        reader.getInterestList().forEach(g -> assertTrue(names.add(g.getGenre()), "Repeated interest"));
        return names;
    }

    @Test
    void startClosesTheSourceAndSendsTheFirstCommandToBooks() {
        consolidation.start("Sci-Fi", "Ficção Científica");
        assertTrue(consolidation.closed(snapshots.id(sciFi)));
        assertFalse(consolidation.closed(snapshots.id(ficcao)));
        verify(publisher).command(eq("books"), argThat(c -> c.command().equals("ChangeBooksGenre") && !c.undo()
                && c.data().path("sourceId").asLong() == snapshots.id(sciFi)));
    }

    @Test
    void refusesUnknownEqualOrMissingGenres() {
        assertThrows(NotFoundException.class, () -> consolidation.start("Unknown", "Sci-Fi"));
        assertThrows(NotFoundException.class, () -> consolidation.start("Sci-Fi", "Unknown"));
        assertThrows(IllegalArgumentException.class, () -> consolidation.start("Sci-Fi", "Sci-Fi"));
        assertThrows(IllegalArgumentException.class, () -> consolidation.start("Sci-Fi", " "));
        assertTrue(processes.findAll().isEmpty());
        verifyNoInteractions(publisher);
    }

    @Test
    void aGenreIsNeverInTwoConsolidationsAtTheSameTime() {
        consolidation.start("Sci-Fi", "Ficção Científica");
        assertThrows(ConflictException.class, () -> consolidation.start("Sci-Fi", "History"));
        assertThrows(ConflictException.class, () -> consolidation.start("Ficção Científica", "History"));
        assertThrows(ConflictException.class, () -> consolidation.start("History", "Sci-Fi"));
    }

    @Test
    void duringTheConsolidationTheTwoGenresCannotBeRenamedOrDeleted() {
        var guard = new GenreConsolidationGuard(consolidation, genres, snapshots);
        var call = mock(JoinPoint.class);
        when(call.getArgs()).thenReturn(new Object[]{"Sci-Fi"}, new Object[]{"Sci-Fi"}, new Object[]{"Ficção Científica"}, new Object[]{"History"});
        assertDoesNotThrow(() -> guard.refuseWhileJoining(call));
        consolidation.start("Sci-Fi", "Ficção Científica");
        assertThrows(ConflictException.class, () -> guard.refuseWhileJoining(call));
        assertThrows(ConflictException.class, () -> guard.refuseWhileJoining(call));
        assertDoesNotThrow(() -> guard.refuseWhileJoining(call));
    }

    @Test
    void theSourceIsDeletedAndPublishedOnlyWhenNothingUsesIt() {
        var book = book("9782826012092", sciFi);
        var process = processes.findById(consolidation.start("Sci-Fi", "Ficção Científica")).orElseThrow();
        assertFalse(consolidation.finish(process));
        assertTrue(genres.findByString("Sci-Fi").isPresent());
        book.reclassify(ficcao);
        entities.flush();
        assertTrue(consolidation.finish(process));
        assertTrue(genres.findByString("Sci-Fi").isEmpty());
        assertTrue(outbox.findAll().stream().anyMatch(e -> e.getRoutingKey().equals("genres.genre.deleted.v1")));
        assertTrue(consolidation.finish(process), "A repeated end has no other effect");
    }

    @Test
    void booksMovesOnlyTheBooksOfTheSourceAndPublishesThem() {
        var moved = book("9782826012092", sciFi);
        var other = book("9789722025065", history);
        assertEquals(1, books.apply("p1", data()));
        assertEquals("Ficção Científica", moved.getGenre().getGenre());
        assertEquals("History", other.getGenre().getGenre());
        assertEquals(1, outbox.findAll().stream().filter(e -> e.getRoutingKey().equals("books.book.changed.v1")).count());
    }

    @Test
    void theUndoOfBooksReturnsOnlyWhatWasMovedAndNobodyChangedLater() {
        var moved = book("9782826012092", sciFi);
        var changedLater = book("9780132350884", sciFi);
        var alwaysTarget = book("9789722025065", ficcao);
        books.apply("p1", data());
        changedLater.reclassify(history);
        entities.flush();
        books.undo("p1", data());
        assertEquals("Sci-Fi", moved.getGenre().getGenre());
        assertEquals("History", changedLater.getGenre().getGenre());
        assertEquals("Ficção Científica", alwaysTarget.getGenre().getGenre());
        assertTrue(items.findAll().isEmpty());
    }

    @Test
    void readersReplacesTheInterestWithoutRepeatingItAndTheUndoRestoresEachReader() {
        var onlySource = reader(1, sciFi, history);
        var both = reader(2, sciFi, ficcao);
        var onlyTarget = reader(3, ficcao);
        assertEquals(2, readers.apply("p1", data()));
        assertEquals(Set.of("Ficção Científica", "History"), names(onlySource));
        assertEquals(Set.of("Ficção Científica"), names(both));
        readers.undo("p1", data());
        assertEquals(Set.of("Sci-Fi", "History"), names(onlySource));
        assertEquals(Set.of("Sci-Fi", "Ficção Científica"), names(both));
        assertEquals(Set.of("Ficção Científica"), names(onlyTarget));
    }

    @Test
    void aServiceThatDoesNotKnowTheTargetYetAsksForAnotherAttempt() {
        var unknown = json.valueToTree(new GenreConsolidation.Data(snapshots.id(sciFi), "Sci-Fi", 999999, "New"));
        assertThrows(ProcessStep.NotReady.class, () -> books.apply("p1", unknown));
        assertThrows(ProcessStep.NotReady.class, () -> readers.apply("p1", unknown));
    }
}
