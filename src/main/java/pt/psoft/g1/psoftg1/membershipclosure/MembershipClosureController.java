package pt.psoft.g1.psoftg1.membershipclosure;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.processes.*;

/** The request of the librarian (P2-FR2) and the state of the process. */
@Tag(name = "Membership closure", description = "Closes the membership of a reader (process across Readers, Lending and Users/Auth)")
@RestController @Profile("readers & domains") @CommandSide
@RequiredArgsConstructor
@RequestMapping("/api/readers/{year}/{seq}/closure")
public class MembershipClosureController {
    public record ClosureView(String processId, String readerNumber, String status, String reason, Instant requestedAt) {
        static ClosureView of(ProcessInstance process) {
            return new ClosureView(process.getId(), process.getSubject(), process.getStatus().name(), process.getReason(), process.getRequestedAt());
        }
    }

    private final MembershipClosure closure;
    private final ProcessEngine engine;

    @Operation(summary = "Closes the membership and disables the account. 200 when completed, 409 when refused or undone, 202 while it is still running")
    @PostMapping
    public ResponseEntity<ClosureView> close(@PathVariable("year") final Integer year, @PathVariable("seq") final Integer seq) {
        final var process = engine.awaitOutcome(closure.start(year + "/" + seq));
        final var uri = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri();
        return switch (process.getStatus()) {
            case COMPLETED -> ResponseEntity.ok().location(uri).body(ClosureView.of(process));
            case UNDONE -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Membership not closed: " + process.getReason());
            default -> ResponseEntity.accepted().location(uri).body(ClosureView.of(process));
        };
    }

    @Operation(summary = "Gets the state of the last closure of a membership")
    @GetMapping
    public ClosureView status(@PathVariable("year") final Integer year, @PathVariable("seq") final Integer seq) {
        final String number = year + "/" + seq;
        return ClosureView.of(engine.latest(MembershipClosure.TYPE, number)
                .orElseThrow(() -> new NotFoundException("No closure of the membership " + number)));
    }
}
