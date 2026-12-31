package pt.psoft.g1.psoftg1.processes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.DomainContext;

/** SUT: ProcessCommandsReceiver with its real records in H2. A command can arrive twice, late, or after its own undo. */
@DataJpaTest @Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProcessCommandsReceiverIT {
    @Autowired private StepRecordRepository records;
    @Autowired private JdbcTemplate db;
    @Autowired private PlatformTransactionManager manager;
    private final ObjectMapper json = new ObjectMapper();
    private final ProcessPublisher publisher = mock(ProcessPublisher.class);
    private final ProcessStep step = mock(ProcessStep.class);
    private ProcessCommandsReceiver receiver;

    @BeforeEach
    void setUp() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists (select 1 from domain_sequence)");
        when(step.command()).thenReturn("Move");
        when(step.apply(anyString(), any())).thenReturn(4);
        receiver = new ProcessCommandsReceiver(json, new DomainContext("books", "command", "1", db), new TransactionTemplate(manager),
                records, publisher, List.of(step));
    }
    @AfterEach void clean() { records.deleteAll(); }

    private Optional<ProcessReply> send(boolean undo) {
        return receiver.execute(new ProcessCommand(1, "p1", "Move", undo, "genres", json.createObjectNode()), step);
    }

    @Test
    void aRepeatedCommandRunsOnceAndHasTheSameReply() {
        assertEquals(send(false), send(false));
        verify(step, times(1)).apply(anyString(), any());
        assertEquals(4, send(false).orElseThrow().changed());
    }

    @Test
    void aRepeatedUndoRunsOnce() {
        send(false);
        assertTrue(send(true).orElseThrow().done());
        assertTrue(send(true).orElseThrow().done());
        verify(step, times(1)).undo(anyString(), any());
    }

    @Test
    void aCommandThatArrivesAfterItsUndoHasNoEffect() {
        assertTrue(send(true).isPresent());
        assertTrue(send(false).isEmpty());
        verify(step, never()).apply(anyString(), any());
        verify(step, never()).undo(anyString(), any());
    }

    @Test
    void aRefusalIsSavedAndItsUndoDoesNotTouchTheData() {
        when(step.apply(anyString(), any())).thenThrow(new ProcessStep.Refused("Active loans"));
        var first = send(false).orElseThrow();
        assertFalse(first.done());
        assertEquals("Active loans", first.reason());
        assertEquals(first, send(false).orElseThrow());
        assertTrue(send(true).orElseThrow().done());
        verify(step, times(1)).apply(anyString(), any());
        verify(step, never()).undo(anyString(), any());
    }

    @Test
    void withoutTheDataThereIsNoReplyAndTheNextAttemptWorks() {
        when(step.apply(anyString(), any())).thenThrow(new ProcessStep.NotReady("Still arriving")).thenReturn(1);
        assertTrue(send(false).isEmpty());
        assertEquals(1, send(false).orElseThrow().changed());
    }

    @Test
    void repliesToTheServiceOfTheOrchestratorAndIgnoresUnknownCommands() throws Exception {
        for (String name : List.of("Move", "Unknown")) {
            receiver.receive(new Message(json.writeValueAsBytes(new ProcessCommand(1, "p-" + name, name, false, "genres", json.createObjectNode())), new MessageProperties()));
        }
        receiver.receive(new Message("not json".getBytes(), new MessageProperties()));
        verify(publisher, times(1)).reply(eq("genres"), argThat(reply -> reply.processId().equals("p-Move") && reply.done()));
        verifyNoMoreInteractions(publisher);
    }
}
