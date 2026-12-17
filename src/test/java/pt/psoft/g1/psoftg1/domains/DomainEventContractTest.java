package pt.psoft.g1.psoftg1.domains;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class DomainEventContractTest {
    private final ObjectMapper json = new ObjectMapper();
    private final DomainSnapshots snapshots = new DomainSnapshots(mock(JdbcTemplate.class), json, mock(EntityManager.class));

    private DomainEvent author(String owner, String body) throws Exception {
        return new DomainEvent(1, "event", owner, "author", 10, 3, false, json.readTree(body));
    }
    @Test void ownerAndIdentityMustMatchTheContract() throws Exception {
        var valid = author("authors", "{\"author_number\":10,\"version\":0,\"name\":\"Alice\",\"bio\":\"Author\"}");
        assertDoesNotThrow(() -> snapshots.validate(valid));
        var wrongOwner = author("books", valid.data().toString());
        assertThrows(IllegalArgumentException.class, () -> snapshots.validate(wrongOwner));
        var wrongId = author("authors", "{\"author_number\":11,\"version\":0,\"name\":\"Alice\",\"bio\":\"Author\"}");
        assertThrows(IllegalArgumentException.class, () -> snapshots.validate(wrongId));
    }
    @Test void missingFieldsAndCredentialsAreRejectedBeforeTheInbox() throws Exception {
        var incomplete = author("authors", "{\"author_number\":10}");
        assertThrows(IllegalArgumentException.class, () -> snapshots.validate(incomplete));
        var credential = author("authors", "{\"author_number\":10,\"version\":0,\"name\":\"Alice\",\"bio\":\"Author\",\"password\":\"secret\"}");
        assertThrows(IllegalArgumentException.class, () -> snapshots.validate(credential));
    }
    @Test void nullableBookDescriptionSurvivesJsonRoundTrip() throws Exception {
        var event = new DomainEvent(1, "event", "books", "book", 3, 5, false,
                json.readTree("{\"pk\":3,\"isbn\":\"9780132350884\",\"title\":\"Clean Code\",\"description\":null,\"version\":0,\"genre_pk\":1,\"authors\":[10]}"));
        var decoded = json.readValue(json.writeValueAsBytes(event), DomainEvent.class);
        assertDoesNotThrow(() -> snapshots.validate(decoded));
        assertTrue(decoded.data().path("description").isNull());
    }
}
