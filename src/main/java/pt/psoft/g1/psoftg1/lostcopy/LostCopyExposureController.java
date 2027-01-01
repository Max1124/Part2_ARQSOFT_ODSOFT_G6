package pt.psoft.g1.psoftg1.lostcopy;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import pt.psoft.g1.psoftg1.domains.CommandSide;

/** Admin control of the release of the lost-copy report (admin only: the security rules end with an admin catch-all). */
@Tag(name = "Lost copies", description = "Release control: exposure of the lost-copy report")
@RestController @Profile("lending & domains") @CommandSide
@RequestMapping("/api/lendings/loss-feature")
public class LostCopyExposureController {
    private final LostCopyExposure exposure;
    public LostCopyExposureController(LostCopyExposure exposure) { this.exposure = exposure; }

    @Operation(summary = "Shows the percentage of lendings for which the lost-copy report is available")
    @GetMapping
    public Map<String, Integer> get() { return Map.of("percent", exposure.percent()); }

    @Operation(summary = "Sets the percentage: 0 turns the feature off (kill switch), 100 releases it to everybody")
    @PutMapping
    public Map<String, Integer> put(@RequestBody Map<String, Integer> body) {
        Integer value = body.get("percent");
        if (value == null) throw new IllegalArgumentException("percent is required");
        exposure.set(value);
        return get();
    }
}
