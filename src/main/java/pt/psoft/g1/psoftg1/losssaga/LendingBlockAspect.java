package pt.psoft.g1.psoftg1.losssaga;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.exceptions.LendingForbiddenException;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;

/**
 * Refuses new lendings for readers blocked by a lost copy or by the closure of the membership. Ordered inside DomainWriteAspect, so the check runs
 * after it took the service lock and is serialised with the loss transaction.
 */
@Aspect @Component @Profile("lending & domains") @Order(-50) @CommandSide
public class LendingBlockAspect {
    private final ReaderLendingBlockRepository blocks;
    public LendingBlockAspect(ReaderLendingBlockRepository blocks) { this.blocks = blocks; }

    @Before("execution(* pt.psoft.g1.psoftg1.lendingmanagement.services.LendingServiceImpl.create(..))")
    public void refuseBlockedReader(JoinPoint call) {
        var request = (CreateLendingRequest) call.getArgs()[0];
        if (blocks.existsByReaderNumber(request.getReaderNumber())) {
            throw new LendingForbiddenException("Reader is blocked from new lendings because of a lost copy or a closed membership");
        }
    }
}
