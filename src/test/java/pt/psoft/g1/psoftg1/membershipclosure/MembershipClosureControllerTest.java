package pt.psoft.g1.psoftg1.membershipclosure;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pt.psoft.g1.psoftg1.exceptions.*;
import pt.psoft.g1.psoftg1.processes.*;

/** The answer to the librarian for each end of the process. */
class MembershipClosureControllerTest {
    private static final String URL = "/api/readers/2026/1/closure";
    private final MembershipClosure closure = mock(MembershipClosure.class);
    private final ProcessEngine engine = mock(ProcessEngine.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new MembershipClosureController(closure, engine))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    private static ProcessInstance process(ProcessStatus status, String reason) {
        var process = new ProcessInstance("p1", MembershipClosure.TYPE, "2026/1", "{}", Instant.now(), Instant.now());
        ReflectionTestUtils.setField(process, "status", status);
        ReflectionTestUtils.setField(process, "reason", reason);
        return process;
    }
    private void ends(ProcessStatus status, String reason) {
        when(closure.start("2026/1")).thenReturn("p1");
        when(engine.awaitOutcome("p1")).thenReturn(process(status, reason));
    }

    @Test
    void completedIs200() throws Exception {
        ends(ProcessStatus.COMPLETED, null);
        mvc.perform(post(URL)).andExpect(status().isOk()).andExpect(header().string("Location", org.hamcrest.Matchers.endsWith(URL)))
                .andExpect(jsonPath("$.readerNumber").value("2026/1")).andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void stillRunningIs202() throws Exception {
        ends(ProcessStatus.RUNNING, null);
        mvc.perform(post(URL)).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    void undoneIs409WithTheReason() throws Exception {
        ends(ProcessStatus.UNDONE, "The reader has active loans: 1");
        mvc.perform(post(URL)).andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("active loans: 1")));
    }

    @Test
    void refusalsBeforeTheStartKeepTheirStatus() throws Exception {
        when(closure.start("2026/1")).thenThrow(new ConflictException("The membership is already closed"));
        when(closure.start("2026/9")).thenThrow(new NotFoundException("Reader not found: 2026/9"));
        mvc.perform(post(URL)).andExpect(status().isConflict());
        mvc.perform(post("/api/readers/2026/9/closure")).andExpect(status().isNotFound());
    }

    @Test
    void theStateOfTheLastClosureCanBeRead() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isNotFound());
        when(engine.latest(MembershipClosure.TYPE, "2026/1")).thenReturn(Optional.of(process(ProcessStatus.UNDOING, "Timed out")));
        mvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UNDOING"));
    }
}
