package pt.psoft.g1.psoftg1.lostcopy;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.domains.CommandSide;

/**
 * Release control of P2-FR3: the share of lendings for which the lost-copy report is available.
 * 0 is the kill switch and the dark launch (deployed, not exposed), 100 is the full release. A lending always gets the same
 * answer for the same percentage, so a librarian who retries does not see the feature appear and disappear.
 * The value lives in memory and starts from {@code lms.lostcopy.exposure-percent}; the release pipeline sets it again after a deploy.
 */
@Component @Profile("lending & domains") @CommandSide
public class LostCopyExposure {
    private final AtomicInteger percent;

    public LostCopyExposure(@Value("${lms.lostcopy.exposure-percent:100}") int percent) {
        this.percent = new AtomicInteger(check(percent));
    }

    public int percent() { return percent.get(); }

    public void set(int value) { percent.set(check(value)); }

    public boolean allows(String lendingNumber) {
        return Math.floorMod(lendingNumber.hashCode(), 100) < percent.get();
    }

    private static int check(int value) {
        if (value < 0 || value > 100) throw new IllegalArgumentException("The exposure is a percentage from 0 to 100");
        return value;
    }
}
