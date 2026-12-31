package pt.psoft.g1.psoftg1.genreconsolidation;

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

/** The request of the librarian (P2-FR1) and the state of the process. */
@Tag(name = "Genre consolidation", description = "Joins a redundant genre to another one (process across Genres, Books and Readers)")
@RestController @Profile("genres & domains") @CommandSide
@RequiredArgsConstructor
@RequestMapping("/api/genres/{name}/consolidation")
public class GenreConsolidationController {
    public record ConsolidationRequest(String target) {}
    public record ConsolidationView(String processId, String source, String target, String status, int booksReclassified,
                                    int readersUpdated, String reason, Instant requestedAt) {}

    private final GenreConsolidation consolidation;
    private final ProcessEngine engine;

    @Operation(summary = "Joins the genre of the address to the target, and deletes it. 200 when completed, 409 when undone, 202 while it is still running")
    @PostMapping
    public ResponseEntity<ConsolidationView> consolidate(@PathVariable final String name, @RequestBody final ConsolidationRequest request) {
        final var process = engine.awaitOutcome(consolidation.start(name, request.target()));
        final var uri = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri();
        return switch (process.getStatus()) {
            case COMPLETED -> ResponseEntity.ok().location(uri).body(view(process));
            case UNDONE -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Consolidation undone: " + process.getReason());
            default -> ResponseEntity.accepted().location(uri).body(view(process));
        };
    }

    @Operation(summary = "Gets the state of the last consolidation of a genre, also after the genre was deleted")
    @GetMapping
    public ConsolidationView status(@PathVariable final String name) {
        return view(engine.latest(GenreConsolidation.TYPE, name)
                .orElseThrow(() -> new NotFoundException("No consolidation of the genre " + name)));
    }

    private ConsolidationView view(ProcessInstance process) {
        final var data = engine.data(process);
        return new ConsolidationView(process.getId(), data.path("source").asText(), data.path("target").asText(),
                process.getStatus().name(), process.changedBy(0), process.changedBy(1), process.getReason(), process.getRequestedAt());
    }
}
