package pt.psoft.g1.psoftg1.losssaga;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.shared.services.ConcurrencyService;

@Tag(name = "Lost copies", description = "Reports the loss of a book copy on an active lending (saga across Lending, Books and Readers)")
@Profile("lending & domains") @CommandSide
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/lendings/{year}/{seq}/loss")
public class LossController {
    public record LossRequest(@Size(max = 900) String commentary) {}
    public record LossView(String sagaId, String lendingNumber, String status, boolean copyMarkedLost,
                           boolean readerBlocked, String reason, Instant requestedAt) {
        static LossView of(LendingLoss loss) {
            return new LossView(loss.getSagaId(), loss.getLendingNumber(), loss.getStatus().name(), loss.isCopyMarked(),
                    loss.isReaderBlocked(), loss.getReason(), loss.getRequestedAt());
        }
    }

    private final LossSagaService saga;
    private final LendingRepository lendings;
    private final ConcurrencyService concurrency;

    @Operation(summary = "Reports a lost copy: closes the lending, marks the copy lost and blocks the reader. 200 when confirmed, 409 when rolled back, 202 while still in progress")
    @PostMapping
    public ResponseEntity<LossView> report(final WebRequest request, @PathVariable("year") final Integer year,
                                           @PathVariable("seq") final Integer seq,
                                           @RequestBody(required = false) final LossRequest body) {
        final String ifMatch = request.getHeader(ConcurrencyService.IF_MATCH);
        if (ifMatch == null || ifMatch.isEmpty() || ifMatch.equals("null")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You must issue a conditional POST using 'if-match'");
        }
        final String number = year + "/" + seq;
        final var outcome = saga.awaitOutcome(saga.report(number, concurrency.getVersionFromIfMatchHeader(ifMatch),
                body == null ? null : body.commentary()));
        final var uri = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri();
        return switch (outcome.getStatus()) {
            case COMPLETED -> ResponseEntity.ok().location(uri).eTag(Long.toString(version(number))).body(LossView.of(outcome));
            case COMPENSATED -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Loss rolled back (saga " + outcome.getSagaId() + "): " + outcome.getReason());
            case REQUESTED -> ResponseEntity.accepted().location(uri).body(LossView.of(outcome));
        };
    }

    @Operation(summary = "Gets the state of the latest loss report of a lending")
    @GetMapping
    public LossView status(@PathVariable("year") final Integer year, @PathVariable("seq") final Integer seq) {
        final String number = year + "/" + seq;
        return LossView.of(saga.latestFor(number).orElseThrow(() -> new NotFoundException("No loss reported for lending " + number)));
    }

    private long version(String number) {
        return lendings.findByLendingNumber(number).map(Lending::getVersion)
                .orElseThrow(() -> new NotFoundException(Lending.class, number));
    }
}
