package pt.psoft.g1.psoftg1.domains;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.*;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Role of a process: its queue, what it is subscribed to, and the elements that exist only in one side. */
class DomainRoleTest {
    @Configuration static class Sides {
        @Bean @CommandSide String commandOnly() { return "c"; }
        @Bean @QuerySide Integer queryOnly() { return 1; }
    }

    private static DomainContext context(String service, String role, String instance) {
        return new DomainContext(service, role, instance, mock(JdbcTemplate.class));
    }
    private static Set<String> subscriptions(DomainContext context, String queue) {
        return new DomainMessaging().domainTopology(context).getDeclarablesByType(Binding.class).stream()
                .filter(b -> b.getExchange().equals(DomainMessaging.EXCHANGE) && b.getDestination().equals(queue))
                .map(Binding::getRoutingKey).collect(Collectors.toSet());
    }

    @Test
    void commandReceivesOnlyTheEventsOfTheOtherServices() {
        var command = context("authors", "command", "1");
        assertEquals("lms.authors.events.v1", command.eventsQueue());
        assertEquals(Set.of("users.#", "genres.#", "books.#", "readers.#", "lending.#"), subscriptions(command, command.eventsQueue()));
    }

    @Test
    void queryAlsoReceivesTheEventsOfItsOwnCommand() {
        var query = context("authors", "query", "1");
        assertEquals("lms.authors.query.1.v1", query.eventsQueue());
        assertEquals(Set.of("authors.#", "users.#", "genres.#", "books.#", "readers.#", "lending.#"), subscriptions(query, query.eventsQueue()));
    }

    @Test
    void twoQueriesOfTheSameServiceNeverShareAQueue() {
        assertNotEquals(context("books", "query", "1").eventsQueue(), context("books", "query", "2").eventsQueue());
    }

    @ParameterizedTest @ValueSource(strings = {"", "reader", "COMMAND"})
    void anInvalidRoleStopsTheStartup(String role) {
        assertThrows(IllegalArgumentException.class, () -> context("books", role, "1"));
    }

    @Test
    void theDatabaseDoesNotReuseOldResults() throws Exception {
        var settings = new java.util.Properties();
        settings.load(getClass().getResourceAsStream("/application-domains.properties"));
        assertTrue(settings.getProperty("spring.datasource.url").contains("OPTIMIZE_REUSE_RESULTS=FALSE"));
    }

    @Test
    void eachSideHasOnlyItsElementsAndTheMonolithHasTheOnesOfTheCommand() {
        var runner = new ApplicationContextRunner().withUserConfiguration(Sides.class);
        runner.withPropertyValues("domain.role=command").run(c -> { assertTrue(c.containsBean("commandOnly")); assertFalse(c.containsBean("queryOnly")); });
        runner.withPropertyValues("domain.role=query").run(c -> { assertFalse(c.containsBean("commandOnly")); assertTrue(c.containsBean("queryOnly")); });
        runner.run(c -> { assertTrue(c.containsBean("commandOnly")); assertFalse(c.containsBean("queryOnly")); });
    }
}
