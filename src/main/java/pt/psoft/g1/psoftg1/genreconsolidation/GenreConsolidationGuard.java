package pt.psoft.g1.psoftg1.genreconsolidation;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;

/**
 * While two genres are being joined, nobody can rename or delete them. It runs inside DomainWriteAspect, after the lock of
 * the service, so a consolidation cannot start between this check and the change.
 */
@Aspect @Component @Profile("genres & domains") @CommandSide @Order(-50)
public class GenreConsolidationGuard {
    private final GenreConsolidation consolidation;
    private final GenreRepository genres;
    private final DomainSnapshots snapshots;
    public GenreConsolidationGuard(GenreConsolidation consolidation, GenreRepository genres, DomainSnapshots snapshots) {
        this.consolidation = consolidation; this.genres = genres; this.snapshots = snapshots;
    }

    @Before("execution(* pt.psoft.g1.psoftg1.genremanagement.services.GenreServiceImpl.update(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.genremanagement.services.GenreServiceImpl.delete(..))")
    public void refuseWhileJoining(JoinPoint call) {
        genres.findByString((String) call.getArgs()[0]).map(snapshots::id).filter(consolidation::involved).ifPresent(id -> {
            throw new ConflictException("The genre is being consolidated");
        });
    }
}
