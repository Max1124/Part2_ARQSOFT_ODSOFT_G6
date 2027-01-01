package pt.psoft.g1.psoftg1.lostcopy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.aspectj.lang.JoinPoint;
import org.hibernate.StaleObjectStateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.domains.DomainContext;
import pt.psoft.g1.psoftg1.domains.DomainJournal;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.LendingForbiddenException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;
import pt.psoft.g1.psoftg1.processes.ProcessEngine;
import pt.psoft.g1.psoftg1.processes.ProcessInstance;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;

/** SUT: LostCopyReport (the rules and the last step in LendingC) and LostCopyGuard. The engine and repositories are doubles. */
class LostCopyReportTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC);
    private final ObjectMapper json = new ObjectMapper();
    private final ProcessEngine engine = mock(ProcessEngine.class);
    private final DomainContext context = mock(DomainContext.class);
    private final DomainJournal journal = mock(DomainJournal.class);
    private final LendingRepository lendings = mock(LendingRepository.class);
    private final LendingLossRepository losses = mock(LendingLossRepository.class);
    private final ReaderLendingBlockRepository blocks = mock(ReaderLendingBlockRepository.class);
    private final Lending lending = mock(Lending.class);
    private LostCopyReport report;

    @BeforeEach
    void setUp() {
        var transactions = new TransactionTemplate(new AbstractPlatformTransactionManager() {
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object tx, TransactionDefinition def) { }
            @Override protected void doCommit(DefaultTransactionStatus status) { }
            @Override protected void doRollback(DefaultTransactionStatus status) { }
        });
        report = new LostCopyReport(engine, context, journal, transactions, mock(EntityManager.class), lendings, losses, blocks, CLOCK);
        var book = mock(Book.class);
        when(book.getIsbn()).thenReturn("978");
        var reader = mock(ReaderDetails.class);
        when(reader.getReaderNumber()).thenReturn("R-1");
        when(lending.getBook()).thenReturn(book);
        when(lending.getReaderDetails()).thenReturn(reader);
        when(lending.getVersion()).thenReturn(3L);
        when(lendings.findByLendingNumber("2026/1")).thenReturn(Optional.of(lending));
        var created = mock(ProcessInstance.class);
        when(created.getId()).thenReturn("p-1");
        when(engine.create(any(), any(), any())).thenReturn(created);
        when(engine.active(LostCopyReport.TYPE)).thenReturn(List.of());
    }

    @Test
    void startCreatesTheProcessUnderTheLockAndThenAdvancesIt() {
        assertEquals("p-1", report.start("2026/1", 3L, "water"));
        var inOrder = inOrder(context, engine);
        inOrder.verify(context).lock();
        inOrder.verify(engine).create(eq(LostCopyReport.TYPE), eq("2026/1"),
                eq(new LostCopyReport.Data("2026/1", "978", "R-1", "water")));
        inOrder.verify(engine).advance("p-1");
    }

    @Test
    void booksIsAskedBeforeReaders() {
        var steps = report.steps();
        assertEquals("books", steps.get(0).service());
        assertEquals("MarkCopyLost", steps.get(0).command());
        assertEquals("readers", steps.get(1).service());
        assertEquals("BlockReader", steps.get(1).command());
    }

    @Test
    void startRefusesWithoutCreatingAnythingWhenTheRulesFail() {
        assertThrows(NotFoundException.class, () -> report.start("2026/9", 3L, null));
        assertThrows(StaleObjectStateException.class, () -> report.start("2026/1", 2L, null));
        when(lending.getReturnedDate()).thenReturn(LocalDate.of(2026, 12, 30));
        assertThrows(ConflictException.class, () -> report.start("2026/1", 3L, null));
        verify(engine, never()).create(any(), any(), any());
        verify(engine, never()).advance(any());
    }

    @Test
    void startRefusesASecondReportOfTheSameLoan() {
        var running = mock(ProcessInstance.class);
        when(running.getSubject()).thenReturn("2026/1");
        when(engine.active(LostCopyReport.TYPE)).thenReturn(List.of(running));
        assertThrows(ConflictException.class, () -> report.start("2026/1", 3L, null));
    }

    @Test
    void finishClosesTheLoanAsLostAndRecordsTheLossAndTheBlock() {
        var process = mock(ProcessInstance.class);
        when(process.getId()).thenReturn("p-1");
        when(engine.data(process)).thenReturn(json.valueToTree(new LostCopyReport.Data("2026/1", "978", "R-1", "water")));
        assertTrue(report.finish(process));
        verify(lending).markLost(3L, "water", LocalDate.of(2026, 12, 31));
        verify(journal).changed(lending);
        verify(losses).save(any(LendingLoss.class));
        verify(blocks).save(any(ReaderLendingBlock.class));
    }

    @Test
    void finishIsSafeToRepeat() {
        var process = mock(ProcessInstance.class);
        when(process.getId()).thenReturn("p-1");
        when(engine.data(process)).thenReturn(json.valueToTree(new LostCopyReport.Data("2026/1", "978", "R-1", null)));
        when(lending.getReturnedDate()).thenReturn(LocalDate.of(2026, 12, 31));
        when(losses.existsById("p-1")).thenReturn(true);
        when(blocks.existsById("p-1")).thenReturn(true);
        assertTrue(report.finish(process));
        verify(lending, never()).markLost(anyLong(), any(), any());
        verify(losses, never()).save(any());
        verify(blocks, never()).save(any());
    }

    @Test
    void aReaderIsBlockedWhileAReportRunsAndAfterIt() {
        assertFalse(report.blocked("R-1"));
        when(blocks.existsByReaderNumber("R-1")).thenReturn(true);
        assertTrue(report.blocked("R-1"));
        when(blocks.existsByReaderNumber("R-1")).thenReturn(false);
        var running = mock(ProcessInstance.class);
        when(engine.active(LostCopyReport.TYPE)).thenReturn(List.of(running));
        when(engine.data(running)).thenReturn(json.valueToTree(new LostCopyReport.Data("2026/1", "978", "R-1", null)));
        assertTrue(report.blocked("R-1"));
        assertFalse(report.blocked("R-2"));
    }

    @Test
    void guardRefusesNewLoansOfABlockedReaderAndChangesOfAReportedLoan() {
        var guard = new LostCopyGuard(report);
        var request = mock(CreateLendingRequest.class);
        when(request.getReaderNumber()).thenReturn("R-1");
        var create = mock(JoinPoint.class);
        when(create.getArgs()).thenReturn(new Object[] {request});
        assertDoesNotThrow(() -> guard.refuseBlockedReader(create));
        when(blocks.existsByReaderNumber("R-1")).thenReturn(true);
        assertThrows(LendingForbiddenException.class, () -> guard.refuseBlockedReader(create));

        var running = mock(ProcessInstance.class);
        when(running.getSubject()).thenReturn("2026/1");
        when(engine.active(LostCopyReport.TYPE)).thenReturn(List.of(running));
        var giveBack = mock(JoinPoint.class);
        when(giveBack.getArgs()).thenReturn(new Object[] {"2026/1"});
        assertThrows(ConflictException.class, () -> guard.refuseWhileReported(giveBack));
        when(giveBack.getArgs()).thenReturn(new Object[] {"2026/2"});
        assertDoesNotThrow(() -> guard.refuseWhileReported(giveBack));
    }
}
