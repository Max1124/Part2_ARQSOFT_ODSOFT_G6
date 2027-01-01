package pt.psoft.g1.psoftg1.lostcopy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.processes.ProcessEngine;
import pt.psoft.g1.psoftg1.processes.ProcessInstance;
import pt.psoft.g1.psoftg1.processes.ProcessStatus;
import pt.psoft.g1.psoftg1.shared.services.ConcurrencyService;

/** HTTP contract of POST/GET /api/lendings/{year}/{seq}/loss: 200 completed, 202 running, 409 undone, 400 without If-Match, 404 unknown. */
class LostCopyControllerTest {
    private final LostCopyReport report = mock(LostCopyReport.class);
    private final ProcessEngine engine = mock(ProcessEngine.class);
    private final LendingRepository lendings = mock(LendingRepository.class);
    private final Lending lending = mock(Lending.class);
    private final LostCopyExposure exposure = new LostCopyExposure(100);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new LostCopyController(report, engine, lendings, new ConcurrencyService(), exposure)).build();
        when(lending.getVersion()).thenReturn(4L);
        when(lendings.findByLendingNumber("2026/1")).thenReturn(Optional.of(lending));
        when(report.start(eq("2026/1"), eq(3L), any())).thenReturn("p-1");
    }

    private ProcessInstance process(ProcessStatus status, int books, int readers, String reason) {
        var p = mock(ProcessInstance.class);
        when(p.getId()).thenReturn("p-1");
        when(p.getSubject()).thenReturn("2026/1");
        when(p.getStatus()).thenReturn(status);
        when(p.changedBy(0)).thenReturn(books);
        when(p.changedBy(1)).thenReturn(readers);
        when(p.getReason()).thenReturn(reason);
        when(p.getRequestedAt()).thenReturn(Instant.parse("2026-12-31T10:00:00Z"));
        return p;
    }

    @Test
    void completedReturns200WithTheNewVersionAndALocation() throws Exception {
        var p = process(ProcessStatus.COMPLETED, 1, 1, null);
        when(engine.awaitOutcome("p-1")).thenReturn(p);
        mvc.perform(post("/api/lendings/2026/1/loss").header("If-Match", "3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"commentary\":\"water damage\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"4\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.copyMarkedLost").value(true))
                .andExpect(jsonPath("$.readerBlocked").value(true));
        verify(report).start("2026/1", 3L, "water damage");
    }

    @Test
    void undoneReturns409() throws Exception {
        var p = process(ProcessStatus.UNDONE, 0, 0, "Reader not found");
        when(engine.awaitOutcome("p-1")).thenReturn(p);
        mvc.perform(post("/api/lendings/2026/1/loss").header("If-Match", "3")).andExpect(status().isConflict());
    }

    @Test
    void stillRunningReturns202() throws Exception {
        var p = process(ProcessStatus.RUNNING, 1, 0, null);
        when(engine.awaitOutcome("p-1")).thenReturn(p);
        mvc.perform(post("/api/lendings/2026/1/loss").header("If-Match", "\"3\""))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.copyMarkedLost").value(true))
                .andExpect(jsonPath("$.readerBlocked").value(false));
    }

    @Test
    void conditionalHeaderIsRequired() throws Exception {
        mvc.perform(post("/api/lendings/2026/1/loss")).andExpect(status().isBadRequest());
        verifyNoInteractions(report);
    }

    @Test
    void statusShowsTheLatestProcessOrNotFound() throws Exception {
        var p = process(ProcessStatus.COMPLETED, 1, 1, null);
        when(engine.latest(LostCopyReport.TYPE, "2026/1")).thenReturn(Optional.of(p));
        mvc.perform(get("/api/lendings/2026/1/loss")).andExpect(status().isOk()).andExpect(jsonPath("$.processId").value("p-1"));
        when(engine.latest(LostCopyReport.TYPE, "2026/2")).thenReturn(Optional.empty());
        mvc.perform(get("/api/lendings/2026/2/loss")).andExpect(status().isNotFound());
    }

    @Test
    void undoneProcessNeverClaimsItsStepsStillHold() throws Exception {
        var p = process(ProcessStatus.UNDONE, 1, 1, "Timed out");
        when(engine.latest(LostCopyReport.TYPE, "2026/1")).thenReturn(Optional.of(p));
        mvc.perform(get("/api/lendings/2026/1/loss"))
                .andExpect(jsonPath("$.copyMarkedLost").value(false))
                .andExpect(jsonPath("$.readerBlocked").value(false));
    }

    @Test
    void killSwitchHidesTheReportAndStartsNothing() throws Exception {
        exposure.set(0);
        mvc.perform(post("/api/lendings/2026/1/loss").header("If-Match", "3")).andExpect(status().isNotFound());
        verifyNoInteractions(report);
    }
}
