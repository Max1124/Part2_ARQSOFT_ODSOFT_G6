package pt.psoft.g1.psoftg1.membershipclosure;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.*;
import jakarta.persistence.EntityManager;
import java.time.*;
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
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;
import pt.psoft.g1.psoftg1.lostcopy.*;
import pt.psoft.g1.psoftg1.processes.*;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.usermanagement.model.*;

/** P2-FR2 with real rules, entities and H2: what each of the three services does and undoes. Only RabbitMQ is a double. */
@DataJpaTest @Import(pt.psoft.g1.psoftg1.configuration.JpaConfig.class)
class MembershipClosureIT {
    @Autowired private EntityManager entities;
    @Autowired private JdbcTemplate db;
    @Autowired private PlatformTransactionManager manager;
    @Autowired private ReaderRepository readers;
    @Autowired private LendingRepository lendings;
    private final LostCopyReport lostCopies = mock(LostCopyReport.class);
    @Autowired private ReaderLendingBlockRepository blocks;
    @Autowired private DisabledAccountRepository disabled;
    @Autowired private ProcessInstanceRepository processes;
    @Autowired private DomainOutboxRepository outbox;
    private final ObjectMapper json = new ObjectMapper();
    private final ProcessPublisher publisher = mock(ProcessPublisher.class);
    private MembershipClosure closure;
    private BlockReaderStep block;
    private DisableAccountStep disable;
    private ReaderDetails reader;
    private String number;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists (select 1 from domain_sequence)");
        ObjectProvider<ProcessDefinition> definitions = mock(ObjectProvider.class);
        when(definitions.stream()).thenAnswer(call -> Stream.of(closure));
        var context = new DomainContext("readers", "command", "1", db);
        var engine = new ProcessEngine(context, new TransactionTemplate(manager), processes, publisher, definitions, entities, json,
                Clock.systemUTC(), 30, 5000, 0);
        closure = new MembershipClosure(engine, context, new TransactionTemplate(manager), readers);
        block = new BlockReaderStep(lendings, lostCopies, blocks, Clock.systemUTC());
        disable = new DisableAccountStep(entities, disabled,
                new DomainJournal(new DomainContext("users", "command", "1", db), new DomainSnapshots(db, json, entities), outbox, json));
        var user = Reader.newReader("closing@example.com", "ReaderLocal!123", "Closing Reader");
        entities.persist(user);
        reader = new ReaderDetails(1, user, "2000-01-01", "912345678", true, false, false, null, new ArrayList<>());
        entities.persist(reader);
        entities.flush();
        number = reader.getReaderNumber();
    }
    private JsonNode data() { return json.valueToTree(new MembershipClosure.Data(number, reader.getReader().getId())); }
    private Lending lending(LocalDate returned) {
        var genre = new Genre("Computers");
        var author = new Author("Robert Martin", "Writer.", null);
        entities.persist(genre); entities.persist(author);
        var book = new Book("9782826012092", "Title", "Description.", genre, new ArrayList<>(List.of(author)), null);
        entities.persist(book);
        var lending = Lending.newBootstrappingLending(book, reader, LocalDate.now().getYear(), 1, LocalDate.now(), returned, 15, 50);
        entities.persist(lending); entities.flush();
        return lending;
    }
    private void finishLast(ProcessStatus status) {
        db.update("update process_instance set status=?", status.name());
        entities.clear();
    }

    @Test
    void startAsksLendingFirst() {
        var process = processes.findById(closure.start(number)).orElseThrow();
        assertEquals(ProcessStatus.RUNNING, process.getStatus());
        assertEquals(List.of("lending", "users"), closure.steps().stream().map(ProcessDefinition.Step::service).toList());
        verify(publisher).command(eq("lending"), argThat(c -> c.command().equals("BlockReader") && !c.undo()
                && c.data().path("readerNumber").asText().equals(number)
                && c.data().path("userId").asLong() == reader.getReader().getId()));
        verify(publisher, never()).command(eq("users"), any());
    }

    @Test
    void refusesAnUnknownReaderAndAMembershipThatIsClosingOrClosed() {
        assertThrows(NotFoundException.class, () -> closure.start("1999/99"));
        closure.start(number);
        entities.flush();
        assertThrows(ConflictException.class, () -> closure.start(number));
        finishLast(ProcessStatus.COMPLETED);
        assertThrows(ConflictException.class, () -> closure.start(number));
        assertEquals(1, processes.count());
    }

    @Test
    void anUndoneClosureCanBeRepeated() {
        closure.start(number);
        entities.flush();
        finishLast(ProcessStatus.UNDONE);
        assertDoesNotThrow(() -> closure.start(number));
    }

    @Test
    void lendingRefusesAReaderWithAnActiveLoanAndDoesNotBlock() {
        lending(null);
        assertThrows(ProcessStep.Refused.class, () -> block.apply("p1", data()));
        assertEquals(0, blocks.count());
    }

    @Test
    void lendingBlocksNewLoansAndKeepsTheHistory() {
        var returned = lending(LocalDate.now());
        assertEquals(1, block.apply("p1", data()));
        entities.flush(); entities.clear();
        assertTrue(lendings.findByLendingNumber(returned.getLendingNumber()).isPresent());
        var call = mock(JoinPoint.class);
        when(call.getArgs()).thenReturn(new Object[]{new CreateLendingRequest("9782826012092", number)});
        when(lostCopies.blocked(number)).thenAnswer(answer -> blocks.existsByReaderNumber(number));
        assertThrows(LendingForbiddenException.class, () -> new LostCopyGuard(lostCopies).refuseBlockedReader(call));
    }

    @Test
    void theUndoOfLendingKeepsABlockBecauseOfALostCopy() {
        blocks.save(new ReaderLendingBlock("loss", number, Instant.now()));
        block.apply("p1", data());
        block.undo("p1", data());
        entities.flush();
        assertEquals(List.of("loss"), blocks.findAll().stream().map(ReaderLendingBlock::getProcessId).toList());
    }

    @Test
    void lendingWaitsForALostCopyThatIsStillBeingReported() {
        when(lostCopies.runningFor(number)).thenReturn(true);
        assertThrows(ProcessStep.NotReady.class, () -> block.apply("p1", data()));
        when(lostCopies.runningFor(number)).thenReturn(false);
        assertEquals(1, block.apply("p1", data()));
    }

    @Test
    void usersDisablesTheAccountPublishesItAndTheUndoEnablesIt() {
        assertEquals(1, disable.apply("p1", data()));
        assertFalse(reader.getReader().isEnabled());
        disable.undo("p1", data());
        assertTrue(reader.getReader().isEnabled());
        entities.flush();
        assertEquals(2, outbox.findAll().stream().filter(e -> e.getRoutingKey().equals("users.user.changed.v1")).count());
        assertEquals(0, disabled.count());
    }

    @Test
    void theUndoDoesNotEnableAnAccountThatWasAlreadyDisabled() {
        reader.getReader().setEnabled(false);
        entities.flush();
        assertEquals(0, disable.apply("p1", data()));
        disable.undo("p1", data());
        assertFalse(reader.getReader().isEnabled());
    }

    @Test
    void usersRefusesAnAccountThatIsNotOfAReader() {
        var librarian = Librarian.newLibrarian("librarian@example.com", "Librarian!123", "Some Librarian");
        entities.persist(librarian); entities.flush();
        var wrong = json.valueToTree(new MembershipClosure.Data(number, librarian.getId()));
        assertThrows(ProcessStep.Refused.class, () -> disable.apply("p1", wrong));
        assertThrows(ProcessStep.Refused.class, () -> disable.apply("p1", json.valueToTree(new MembershipClosure.Data(number, 999999))));
        assertTrue(librarian.isEnabled());
    }
}
