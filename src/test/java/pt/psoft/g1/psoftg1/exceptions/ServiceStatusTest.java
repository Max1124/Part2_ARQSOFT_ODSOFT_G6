package pt.psoft.g1.psoftg1.exceptions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ServiceStatusTest {
    @Test void unavailableServicePreserves503() {
        var response = new GlobalExceptionHandler().handleServiceStatus(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Users is unavailable"));
        assertEquals(503, response.getStatusCode().value());
    }
    @Test void rejectedReferencePreserves409() {
        var response = new GlobalExceptionHandler().handleServiceStatus(
                new ResponseStatusException(HttpStatus.CONFLICT, "Genre was deleted"));
        assertEquals(409, response.getStatusCode().value());
    }
}
