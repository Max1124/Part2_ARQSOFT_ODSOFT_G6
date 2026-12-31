package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Preserves existing services, wrapping each owner mutation and its outbox in one transaction. */
@Aspect @Component @Profile("domains") @Order(-100)
public class DomainWriteAspect {
    private static final Set<String> WRITES = Set.of("create", "update", "partialUpdate", "save", "delete",
            "setReturned", "renew", "removeBookPhoto", "removeAuthorPhoto", "removeReaderPhoto", "validateAndStore");
    private static final Map<String, String> OWNERS = Map.of(
            "AuthorServiceImpl", "authors", "GenreServiceImpl", "genres", "BookServiceImpl", "books",
            "ReaderServiceImpl", "readers", "NotificationPreferenceService", "readers",
            "LendingServiceImpl", "lending", "UserService", "users");
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final DomainJournal journal;
    private final JdbcTemplate db;
    private final GenreReferencesPublisher references;
    public DomainWriteAspect(DomainContext context, TransactionTemplate transactions, EntityManager entities,
                             DomainJournal journal, JdbcTemplate db, GenreReferencesPublisher references) {
        this.context = context; this.transactions = transactions; this.entities = entities; this.journal = journal; this.db = db;
        this.references = references;
    }
    @Around("execution(* pt.psoft.g1.psoftg1.authormanagement.services.AuthorServiceImpl.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.genremanagement.services.GenreServiceImpl.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.bookmanagement.services.BookServiceImpl.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.readermanagement.services.ReaderServiceImpl.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.readermanagement.services.NotificationPreferenceService.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.lendingmanagement.services.LendingServiceImpl.*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.usermanagement.services.UserService.*(..))")
    public Object write(ProceedingJoinPoint call) throws Throwable {
        if (!WRITES.contains(call.getSignature().getName())) return call.proceed();
        String owner = OWNERS.get(call.getSignature().getDeclaringType().getSimpleName());
        if (context.query() || !context.name().equals(owner)) throw new IllegalStateException("Mutation belongs to the Command of " + owner);
        String method = call.getSignature().getName();
        boolean checkReferences = Set.of("create", "save").contains(method)
                || owner.equals("books") && method.equals("update")
                    && ((pt.psoft.g1.psoftg1.bookmanagement.services.UpdateBookRequest) call.getArgs()[0]).getGenre() != null
                || owner.equals("readers") && method.equals("update")
                    && ((pt.psoft.g1.psoftg1.readermanagement.services.UpdateReaderRequest) call.getArgs()[1]).getInterestList() != null;
        return transactions.execute(status -> {
            context.lock();
            var genreIds = owner.equals("genres") && method.equals("delete")
                    ? db.queryForList("select pk from genre where genre=?", Long.class, call.getArgs()[0]) : List.<Long>of();
            Long deletedGenre = genreIds.isEmpty() ? null : genreIds.get(0);
            if (deletedGenre != null && db.queryForObject("select count(*) from genre_reference where genre_id=?", Long.class, deletedGenre) > 0) {
                throw new pt.psoft.g1.psoftg1.exceptions.ConflictException("Genre has active or pending references in another service");
            }
            try {
                Object result = call.proceed();
                entities.flush();
                if (deletedGenre != null) journal.record("genre", deletedGenre, true);
                Object aggregate = result instanceof Optional<?> optional ? optional.orElse(null) : result;
                if (aggregate != null) {
                    if (checkReferences && aggregate instanceof pt.psoft.g1.psoftg1.bookmanagement.model.Book book) {
                        var ids = db.queryForList("select pk from genre where genre=?", Long.class, book.getGenre().getGenre());
                        references.reserve("books", book.getIsbn(), book.getVersion(), ids);
                    }
                    if (checkReferences && aggregate instanceof pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails reader) {
                        var ids = db.queryForList("select interest_list_pk from reader_details_interest_list where reader_details_pk=?", Long.class,
                                entities.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(reader));
                        references.reserve("readers", reader.getReaderNumber(), reader.getVersion(), ids);
                    }
                    journal.changed(aggregate);
                    if (aggregate instanceof pt.psoft.g1.psoftg1.lendingmanagement.model.Lending lending) {
                        for (Long fineId : db.queryForList("select pk from fine where lending_pk=?", Long.class,
                                entities.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(lending))) {
                            journal.record("fine", fineId, false);
                        }
                    }
                }
                return result;
            } catch (RuntimeException | Error ex) { throw ex; }
            catch (Throwable ex) { throw new IllegalStateException("Owner mutation failed", ex); }
        });
    }
}
