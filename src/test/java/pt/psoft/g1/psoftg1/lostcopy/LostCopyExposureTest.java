package pt.psoft.g1.psoftg1.lostcopy;

import static org.junit.jupiter.api.Assertions.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** SUT: the release control of P2-FR3 (dark launch, progressive exposure, kill switch). */
class LostCopyExposureTest {
    @Test
    void zeroIsTheKillSwitchAndHundredIsFullRelease() {
        var exposure = new LostCopyExposure(0);
        assertTrue(IntStream.range(1, 200).noneMatch(i -> exposure.allows("2026/" + i)));
        exposure.set(100);
        assertTrue(IntStream.range(1, 200).allMatch(i -> exposure.allows("2026/" + i)));
    }

    @Test
    void aShareOfTheLendingsIsExposedAndTheAnswerIsStable() {
        var exposure = new LostCopyExposure(50);
        long exposed = IntStream.range(1, 1001).filter(i -> exposure.allows("2026/" + i)).count();
        assertTrue(exposed > 400 && exposed < 600, "about half, was " + exposed);
        assertEquals(exposure.allows("2026/7"), exposure.allows("2026/7"));
    }

    @Test
    void exposureCanOnlyBeAPercentage() {
        assertThrows(IllegalArgumentException.class, () -> new LostCopyExposure(101));
        assertThrows(IllegalArgumentException.class, () -> new LostCopyExposure(100).set(-1));
    }

    @Test
    void theAdminEndpointReadsAndChangesIt() {
        var exposure = new LostCopyExposure(100);
        var controller = new LostCopyExposureController(exposure);
        assertEquals(100, controller.get().get("percent"));
        assertEquals(10, controller.put(java.util.Map.of("percent", 10)).get("percent"));
        assertEquals(10, exposure.percent());
        assertThrows(IllegalArgumentException.class, () -> controller.put(java.util.Map.of()));
    }
}
