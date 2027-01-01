package pt.psoft.g1.psoftg1.lostcopy;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.LendingForbiddenException;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;

/**
 * While a loss is reported, its loan cannot be returned or renewed. A reader with a lost copy or a closed membership cannot borrow.
 * It runs inside DomainWriteAspect, after the lock of the service, so a report cannot start between this check and the change.
 */
@Aspect @Component @Profile("lending & domains") @CommandSide @Order(-50)
public class LostCopyGuard {
    private final LostCopyReport report;
    public LostCopyGuard(LostCopyReport report) { this.report = report; }

    @Before("execution(* pt.psoft.g1.psoftg1.lendingmanagement.services.LendingServiceImpl.create(..))")
    public void refuseBlockedReader(JoinPoint call) {
        var request = (CreateLendingRequest) call.getArgs()[0];
        if (report.blocked(request.getReaderNumber())) {
            throw new LendingForbiddenException("Reader is blocked from new lendings because of a lost copy or a closed membership");
        }
    }

    @Before("execution(* pt.psoft.g1.psoftg1.lendingmanagement.services.LendingServiceImpl.setReturned(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.lendingmanagement.services.LendingServiceImpl.renew(..))")
    public void refuseWhileReported(JoinPoint call) {
        if (report.underReport((String) call.getArgs()[0])) throw new ConflictException("The loss of this lending is being reported");
    }
}
