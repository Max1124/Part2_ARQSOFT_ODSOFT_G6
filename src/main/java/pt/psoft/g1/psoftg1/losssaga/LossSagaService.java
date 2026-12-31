package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.DomainContext;
import pt.psoft.g1.psoftg1.domains.DomainJournal;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;

/**
 * Lending's side of the lost-copy saga (choreography, Lending initiates and keeps the state).
 * Every state change runs in one transaction that first takes the service lock, so replies, the timeout job and
 * the relayer cannot race each other; only the first terminal transition wins.
 */
@Service @Profile("lending & domains") @CommandSide
public class LossSagaService implements SagaParticipant, SagaPublishListener {
    private static final Logger LOG = LoggerFactory.getLogger(LossSagaService.class);
    private final DomainContext context;
    private final DomainJournal journal;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final LendingRepository lendings;
    private final LendingLossRepository losses;
    private final ReaderLendingBlockRepository blocks;
    private final SagaOutboxWriter outbox;
    private final Clock clock;
    private final Duration timeout;
    private final long waitMs;

    public LossSagaService(DomainContext context, DomainJournal journal, TransactionTemplate transactions, EntityManager entities,
                           LendingRepository lendings, LendingLossRepository losses, ReaderLendingBlockRepository blocks,
                           SagaOutboxWriter outbox, Clock clock,
                           @Value("${lms.saga.timeout-seconds:30}") long timeoutSeconds,
                           @Value("${lms.saga.wait-ms:10000}") long waitMs) {
        this.context = context; this.journal = journal; this.transactions = transactions; this.entities = entities;
        this.lendings = lendings; this.losses = losses; this.blocks = blocks; this.outbox = outbox; this.clock = clock;
        this.timeout = Duration.ofSeconds(timeoutSeconds); this.waitMs = waitMs;
    }

    /** Closes the loan, blocks new loans of its reader and announces LoanLostReported, all in one local transaction. */
    public String report(String lendingNumber, long desiredVersion, String commentary) {
        return transactions.execute(s -> {
            context.lock();
            Lending lending = lendings.findByLendingNumber(lendingNumber)
                    .orElseThrow(() -> new NotFoundException(Lending.class, lendingNumber));
            if (lending.getReturnedDate() != null) throw new ConflictException("Lending is not active");
            var now = Instant.now(clock);
            lending.markLost(desiredVersion, commentary, LocalDate.now(clock));
            lendings.save(lending);
            entities.flush();
            journal.changed(lending);
            String sagaId = UUID.randomUUID().toString();
            String isbn = lending.getBook().getIsbn();
            String reader = lending.getReaderDetails().getReaderNumber();
            losses.save(new LendingLoss(sagaId, lendingNumber, isbn, reader, now, now.plus(timeout)));
            blocks.save(new ReaderLendingBlock(sagaId, reader, now));
            outbox.append(SagaEvent.LOAN_LOST_REPORTED, sagaId, lendingNumber, isbn, reader, null);
            return sagaId;
        });
    }

    /** Waits for a terminal state up to {@code lms.saga.wait-ms}; returns the latest state either way. */
    public LendingLoss awaitOutcome(String sagaId) {
        long until = System.currentTimeMillis() + waitMs;
        LendingLoss loss = current(sagaId);
        while (loss.pending() && System.currentTimeMillis() < until) {
            try { Thread.sleep(100); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
            loss = current(sagaId);
        }
        return loss;
    }

    public LendingLoss current(String sagaId) {
        entities.clear(); // the request-scoped persistence context would otherwise hide commits made by other threads
        return losses.findById(sagaId).orElseThrow(() -> new NotFoundException(LendingLoss.class, sagaId));
    }

    public java.util.Optional<LendingLoss> latestFor(String lendingNumber) {
        entities.clear();
        return losses.findFirstByLendingNumberOrderByRequestedAtDesc(lendingNumber);
    }

    @Override public boolean handles(String type) {
        return type.equals(SagaEvent.COPY_MARKED_LOST) || type.equals(SagaEvent.READER_BLOCKED)
                || type.equals(SagaEvent.COPY_LOSS_FAILED) || type.equals(SagaEvent.READER_BLOCK_FAILED);
    }

    @Override public void on(SagaEvent event) {
        transactions.executeWithoutResult(s -> {
            context.lock();
            var loss = losses.findById(event.sagaId()).orElse(null);
            if (loss == null || !loss.pending()) return; // late or duplicated reply
            switch (event.type()) {
                case SagaEvent.COPY_MARKED_LOST -> loss.copyMarked();
                case SagaEvent.READER_BLOCKED -> loss.readerBlocked();
                default -> compensate(loss, event.reason());
            }
        });
    }

    /** The saga-starting event could not be published within the configured attempts. */
    @Override public void onAbandoned(SagaEvent event) {
        rollBack(event.sagaId(), "Message broker unavailable; the loss was not reported");
    }

    @Scheduled(fixedDelayString = "${lms.saga.timeout-check-ms:1000}", initialDelay = 5000)
    public void rollBackExpired() {
        var expired = losses.findByStatusAndDeadlineBefore(LossStatus.REQUESTED, Instant.now(clock));
        for (var loss : expired) rollBack(loss.getSagaId(), "Timed out waiting for Books and Readers");
    }

    private void rollBack(String sagaId, String reason) {
        transactions.executeWithoutResult(s -> {
            context.lock();
            losses.findById(sagaId).filter(LendingLoss::pending).ifPresent(loss -> compensate(loss, reason));
        });
    }

    private void compensate(LendingLoss loss, String reason) {
        LOG.warn("Lost-copy saga {} rolled back: {}", loss.getSagaId(), reason);
        loss.compensated(reason);
        lendings.findByLendingNumber(loss.getLendingNumber()).filter(l -> l.getReturnedDate() != null).ifPresent(lending -> {
            lending.reopen();
            lendings.save(lending);
            entities.flush();
            journal.changed(lending);
        });
        blocks.deleteById(loss.getSagaId());
        outbox.append(SagaEvent.LOAN_LOSS_REVERTED, loss.getSagaId(), loss.getLendingNumber(), loss.getIsbn(), loss.getReaderNumber(), reason);
    }
}
