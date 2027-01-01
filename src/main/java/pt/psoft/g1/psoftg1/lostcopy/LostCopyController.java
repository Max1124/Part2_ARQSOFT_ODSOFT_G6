package pt.psoft.g1.psoftg1.lostcopy;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.processes.*;
import pt.psoft.g1.psoftg1.shared.services.ConcurrencyService;

/** The request of the librarian (P2-FR3) and the state of the process. */
@Tag(name = "Lost copies", description = "Reports the loss of a book copy on an active lending (process across Lending, Books and Readers)")
@RestController @Profile("lending & domains") @CommandSide
@RequiredArgsConstructor
@RequestMapping("/api/lendings/{year}/{seq}/loss")
public class LostCopyController {
    public record LossRequest(@Size(max = 900) String commentary) {}
    public record LossView(String processId, String lendingNumber, String status, boolean copyMarkedLost,
                           boolean readerBlocked, String reason, Instant requestedAt) {}

    private final LostCopyReport report;
    private final ProcessEngine engine;
    private final LendingRepository lendings;
    private final ConcurrencyService concurrency;
    private final LostCopyExposure exposure;

    @Operation(summary = "Reports a lost copy: marks the copy lost, blocks the reader and closes the lending. 200 when completed, 409 when undone, 202 while it is still running")
    @PostMapping
    public ResponseEntity<LossView> report(final WebRequest request, @PathVariable("year") final Integer year,
                                           @PathVariable("seq") final Integer seq,
                                           @RequestBody(required = false) final LossRequest body) {
        final String number = year + "/" + seq;
        if (!exposure.allows(number)) throw new NotFoundException("The lost-copy report is not available yet");
        final String ifMatch = request.getHeader(ConcurrencyService.IF_MATCH);
        if (ifMatch == null || ifMatch.isEmpty() || ifMatch.equals("null")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You must issue a conditional POST using 'if-match'");
        }        final var process = engine.awaitOutcome(report.start(number, concurrency.getVersionFromIfMatchHeader(ifMatch),
                body == null ? null : body.commentary()));
        final var uri = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri();
        return switch (process.getStatus()) {
            case COMPLETED -> ResponseEntity.ok().location(uri).eTag(Long.toString(version(number))).body(view(process));
            case UNDONE -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Loss report undone: " + process.getReason());
            default -> ResponseEntity.accepted().location(uri).body(view(process));
        };
    }

    @Operation(summary = "Gets the state of the latest loss report of a lending")
    @GetMapping
    public LossView status(@PathVariable("year") final Integer year, @PathVariable("seq") final Integer seq) {
        final String number = year + "/" + seq;
        return view(engine.latest(LostCopyReport.TYPE, number)
                .orElseThrow(() -> new NotFoundException("No loss reported for lending " + number)));
    }

    private LossView view(ProcessInstance process) {
        final boolean kept = process.getStatus() != ProcessStatus.UNDONE && process.getStatus() != ProcessStatus.UNDOING;
        return new LossView(process.getId(), process.getSubject(), process.getStatus().name(),
                kept && process.changedBy(0) > 0, kept && process.changedBy(1) > 0, process.getReason(), process.getRequestedAt());
    }

    private long version(String number) {
        return lendings.findByLendingNumber(number).map(Lending::getVersion)
                .orElseThrow(() -> new NotFoundException(Lending.class, number));
    }
}
