package pt.psoft.g1.psoftg1.losssaga;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.domains.DomainContext;

/** Books' side of the saga: records the lost copy and answers with CopyMarkedLost or CopyLossFailed. */
@Service @Profile("books & domains") @CommandSide
public class LostCopyHandler implements SagaParticipant {
    private static final Logger LOG = LoggerFactory.getLogger(LostCopyHandler.class);
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final LostCopyRepository copies;
    private final BookRepository books;
    private final SagaOutboxWriter outbox;
    private final Clock clock;
    public LostCopyHandler(DomainContext context, TransactionTemplate transactions, LostCopyRepository copies,
                           BookRepository books, SagaOutboxWriter outbox, Clock clock) {
        this.context = context; this.transactions = transactions; this.copies = copies; this.books = books;
        this.outbox = outbox; this.clock = clock;
    }
    @Override public boolean handles(String type) {
        return type.equals(SagaEvent.LOAN_LOST_REPORTED) || type.equals(SagaEvent.LOAN_LOSS_REVERTED);
    }
    @Override public void on(SagaEvent event) {
        if (event.type().equals(SagaEvent.LOAN_LOSS_REVERTED)) revert(event); else record(event);
    }

    private void record(SagaEvent event) {
        try {
            transactions.executeWithoutResult(s -> {
                context.lock();
                if (copies.existsById(event.sagaId())) return;
                if (books.findByIsbn(event.isbn()).isEmpty()) throw new IllegalStateException("Book not found");
                copies.save(new LostCopy(event.sagaId(), event.lendingNumber(), event.isbn(), ParticipantStatus.ACTIVE, Instant.now(clock)));
                outbox.append(SagaEvent.COPY_MARKED_LOST, event.sagaId(), event.lendingNumber(), event.isbn(), event.readerNumber(), null);
            });
        } catch (RuntimeException ex) {
            LOG.warn("Lost copy of saga {} cannot be recorded: {}", event.sagaId(), ex.getMessage());
            transactions.executeWithoutResult(s -> {
                context.lock();
                outbox.append(SagaEvent.COPY_LOSS_FAILED, event.sagaId(), event.lendingNumber(), event.isbn(), event.readerNumber(),
                        "Copy cannot be marked lost: " + ex.getMessage());
            });
        }
    }

    private void revert(SagaEvent event) {
        transactions.executeWithoutResult(s -> {
            context.lock();
            copies.findById(event.sagaId()).ifPresentOrElse(LostCopy::revert, () -> copies.save(
                    new LostCopy(event.sagaId(), event.lendingNumber(), event.isbn(), ParticipantStatus.REVERTED, Instant.now(clock))));
        });
    }
}
