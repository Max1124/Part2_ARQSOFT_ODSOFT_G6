package pt.psoft.g1.psoftg1.domains;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.*;

/** A new Q receives its data: the request of the Q, the answer of the C, and the end of the history. RabbitMQ is a double, H2 is real. */
class SnapshotTest {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final EmbeddedDatabase database = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
    private final JdbcTemplate db = new JdbcTemplate(database);
    private final List<Message> sent = new ArrayList<>();
    private SnapshotRequestsReceiver receiver;

    @BeforeEach
    void setUp() {
        db.execute("create table domain_outbox(id varchar(50) primary key, revision bigint, payload clob)");
        receiver = new SnapshotRequestsReceiver(rabbit, new DomainContext("authors", "command", "1", db), db, new ObjectMapper());
        doAnswer(call -> {
            sent.add(call.getArgument(2));
            ((CorrelationData) call.getArgument(3)).getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }
    @AfterEach void close() { database.shutdown(); }

    private void event(String id, int revision, int author) {
        db.update("insert into domain_outbox values(?,?,?)", id, revision,
                "{\"kind\":\"author\",\"aggregateId\":" + author + ",\"revision\":" + revision + "}");
    }
    private static Message request(String queue) { return new Message(queue.getBytes(StandardCharsets.UTF_8), new MessageProperties()); }

    @Test
    void commandSendsOnlyTheLastEventOfEachAggregateAndThenTheEnd() {
        event("a", 1, 10); event("b", 2, 20); event("c", 3, 10);
        receiver.receive(request("lms.books.query.1.v1"));
        assertEquals(3, sent.size());
        assertTrue(new String(sent.get(0).getBody()).contains("\"aggregateId\":20"));
        assertTrue(new String(sent.get(1).getBody()).contains("\"revision\":3"));
        assertEquals(SnapshotRequestsReceiver.COMPLETE, sent.get(2).getMessageProperties().getType());
        assertEquals("authors", new String(sent.get(2).getBody()));
        verify(rabbit, times(3)).send(eq(""), eq("lms.books.query.1.v1"), any(Message.class), any(CorrelationData.class));
    }

    @Test
    void commandAnswersOnlyToTheQueueOfAQuery() {
        event("a", 1, 10);
        receiver.receive(request("lms.books.events.v1"));
        assertTrue(sent.isEmpty());
    }

    @Test
    void withoutConfirmationTheEndIsNotSent() {
        for (int i = 1; i <= 200; i++) event("e" + i, i, i);
        doAnswer(call -> {
            sent.add(call.getArgument(2));
            ((CorrelationData) call.getArgument(3)).getFuture().complete(new CorrelationData.Confirm(false, "nack"));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        receiver.receive(request("lms.books.query.1.v1"));
        assertEquals(200, sent.size());
    }

    @Test
    void queryAsksOnlyForTheHistoryThatIsMissing() {
        var received = mock(DomainSnapshotStateRepository.class);
        when(received.existsById(anyString())).thenAnswer(call -> !call.getArgument(0).equals("lending"));
        new SnapshotRequestsPublisher(rabbit, new DomainContext("books", "query", "1", db), received).request();
        verify(rabbit).send(eq(DomainMessaging.SNAPSHOTS), eq("lending"), argThat((Message m) -> new String(m.getBody()).equals("lms.books.query.1.v1")));
        verifyNoMoreInteractions(rabbit);
    }

    @Test
    void theEndOfTheHistoryIsStoredAndIsNotAnEvent() {
        var received = mock(DomainSnapshotStateRepository.class);
        var inbox = mock(DomainInboxRepository.class);
        var end = request("authors");
        end.getMessageProperties().setType(SnapshotRequestsReceiver.COMPLETE);
        new DomainEventsReceiver(new ObjectMapper(), inbox, mock(DomainSnapshots.class), received).receive(end);
        verify(received).save(argThat(state -> state.getOwner().equals("authors")));
        verifyNoInteractions(inbox);
    }
}
