package pt.psoft.g1.psoftg1.domains;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;

/** Class SUT: RoleFilter. What a Q refuses, and what C and Q let through. */
class RoleFilterTest {
    private final FilterChain chain = mock(FilterChain.class);
    private final DomainStartup startup = mock(DomainStartup.class);

    private MockHttpServletResponse send(String role, boolean ready, String method, String path) throws Exception {
        when(startup.ready()).thenReturn(ready);
        @SuppressWarnings("unchecked") ObjectProvider<DomainStartup> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(startup);
        var context = new DomainContext("books", role, "2", mock(JdbcTemplate.class));
        var response = new MockHttpServletResponse();
        new RoleFilter(context, provider).doFilter(new MockHttpServletRequest(method, path), response, chain);
        return response;
    }

    @ParameterizedTest @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void queryRefusesEveryChange(String method) throws Exception {
        var response = send("query", true, method, "/api/books/1");
        assertEquals(405, response.getStatus());
        assertEquals("GET, HEAD", response.getHeader("Allow"));
        verify(chain, never()).doFilter(any(), any());
    }

    @ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
    void queryAnswersReadsAndSaysWhoAnswered(String method) throws Exception {
        assertEquals("books-q2", send("query", true, method, "/api/books/1").getHeader(RoleFilter.INSTANCE_HEADER));
        verify(chain).doFilter(any(), any());
    }

    @Test
    void queryWithoutItsDataSends503SoTheGatewayAsksTheCommand() throws Exception {
        assertEquals(503, send("query", false, "GET", "/api/books/1").getStatus());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void queryWithoutItsDataStillShowsItsState() throws Exception {
        send("query", false, "GET", "/api/system/health");
        verify(chain).doFilter(any(), any());
    }

    @ParameterizedTest @ValueSource(strings = {"GET", "POST", "PUT", "PATCH", "DELETE"})
    void commandAcceptsChangesAndAlsoReads(String method) throws Exception {
        assertEquals("books-c", send("command", true, method, "/api/books/1").getHeader(RoleFilter.INSTANCE_HEADER));
        verify(chain).doFilter(any(), any());
    }
}
