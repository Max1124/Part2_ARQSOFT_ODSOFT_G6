package pt.psoft.g1.psoftg1.processes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.DomainContext;

/** SUT: ProcessEngine with its real state in H2. RabbitMQ is a double and the clock is controlled. */
@DataJpaTest @Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProcessEngineIT {
    @Autowired private ProcessInstanceRepository processes;
    @Autowired private JdbcTemplate db;
    @Autowired private EntityManager entities;
    @Autowired private PlatformTransactionManager manager;
    private final ProcessPublisher publisher = mock(ProcessPublisher.class);
    private final Clock clock = mock(Clock.class);
    private final TwoSteps definition = new TwoSteps();
    private Instant now = Instant.parse("2026-12-31T10:00:00Z");
    private ProcessEngine engine;
    private String id;

    static class TwoSteps implements ProcessDefinition {
        boolean canFinish = true;
        int finished;
        @Override public String type() { return "test"; }
        @Override public List<Step> steps() { return List.of(new Step("books", "First"), new Step("readers", "Second")); }
        @Override public boolean finish(ProcessInstance process) { finished++; return canFinish; }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists (select 1 from domain_sequence)");
        when(clock.instant()).thenAnswer(call -> now);
        ObjectProvider<ProcessDefinition> definitions = mock(ObjectProvider.class);
        when(definitions.stream()).thenAnswer(call -> Stream.of(definition));
        engine = new ProcessEngine(new DomainContext("genres", "command", "1", db), new TransactionTemplate(manager), processes,
                publisher, definitions, entities, new ObjectMapper(), clock, 30, 5000, 0);
        id = engine.create("test", "Sci-Fi", Map.of("sourceId", 1)).getId();
        engine.advance(id);
    }
    @AfterEach void clean() { processes.deleteAll(); }

    private ProcessStatus status() { return processes.findById(id).orElseThrow().getStatus(); }
    private void reply(String command, boolean undo, boolean done, int changed, String reason) {
        engine.onReply(new ProcessReply(1, id, command, undo, done, changed, reason));
    }
    private void sent(String service, String command, boolean undo, int times) {
        verify(publisher, times(times)).command(eq(service), argThat(c -> c.command().equals(command) && c.undo() == undo && c.replyTo().equals("genres")));
    }

    @Test
    void doesOneStepAtATimeAndThenFinishes() {
        sent("books", "First", false, 1);
        sent("readers", "Second", false, 0);
        reply("First", false, true, 3, null);
        sent("readers", "Second", false, 1);
        reply("Second", false, true, 2, null);
        assertEquals(ProcessStatus.COMPLETED, status());
        var process = processes.findById(id).orElseThrow();
        assertEquals(List.of(3, 2), List.of(process.changedBy(0), process.changedBy(1)));
    }

    @Test
    void afterAllStepsItWaitsUntilItCanFinishAndNeverUndoes() {
        definition.canFinish = false;
        reply("First", false, true, 1, null);
        reply("Second", false, true, 1, null);
        now = now.plusSeconds(3600);
        engine.continueAll();
        assertEquals(ProcessStatus.FINISHING, status());
        definition.canFinish = true;
        engine.continueAll();
        assertEquals(ProcessStatus.COMPLETED, status());
    }

    @Test
    void whenTheFirstStepRefusesThereIsNothingToUndo() {
        reply("First", false, false, 0, "Not allowed");
        assertEquals(ProcessStatus.UNDONE, status());
        assertEquals("Not allowed", processes.findById(id).orElseThrow().getReason());
        sent("books", "First", true, 0);
    }

    @Test
    void whenTheSecondStepRefusesOnlyTheFirstIsUndone() {
        reply("First", false, true, 3, null);
        reply("Second", false, false, 0, "Not allowed");
        assertEquals(ProcessStatus.UNDOING, status());
        sent("books", "First", true, 1);
        sent("readers", "Second", true, 0);
        reply("First", true, true, 0, null);
        assertEquals(ProcessStatus.UNDONE, status());
        assertEquals(0, definition.finished);
    }

    @Test
    void whenTheTimeEndsTheStepWithoutAnswerIsUndoneTooAndAStoppedServiceDoesNotDelayTheOthers() {
        reply("First", false, true, 3, null);
        now = now.plusSeconds(31);
        engine.continueAll();
        sent("books", "First", true, 1);
        sent("readers", "Second", true, 1);
        reply("First", true, true, 0, null);
        assertEquals(ProcessStatus.UNDOING, status());
        now = now.plusSeconds(600);
        engine.continueAll();
        sent("books", "First", true, 1);
        sent("readers", "Second", true, 2);
        reply("Second", true, true, 0, null);
        assertEquals(ProcessStatus.UNDONE, status());
        assertTrue(processes.findById(id).orElseThrow().getReason().contains("readers"));
    }

    @Test
    void repeatsACommandWithoutAnswerOnlyAfterTheInterval() {
        now = now.plusSeconds(4);
        engine.continueAll();
        sent("books", "First", false, 1);
        now = now.plusSeconds(2);
        engine.continueAll();
        sent("books", "First", false, 2);
    }

    @Test
    void repeatedAndLateRepliesHaveNoEffect() {
        reply("First", false, true, 3, null);
        reply("First", false, true, 3, null);
        assertEquals(1, processes.findById(id).orElseThrow().getStep());
        reply("Second", false, false, 0, "Not allowed");
        reply("Second", false, true, 1, null);
        assertEquals(ProcessStatus.UNDOING, status());
        engine.onReply(new ProcessReply(1, "unknown", "First", false, true, 0, null));
    }
}
