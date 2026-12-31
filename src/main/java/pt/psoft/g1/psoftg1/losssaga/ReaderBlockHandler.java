package pt.psoft.g1.psoftg1.losssaga;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.DomainContext;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

/** Readers' side of the saga: blocks the reader and answers with ReaderBlockedForLostCopy or ReaderBlockFailed. */
@Service @Profile("readers & domains") @CommandSide
public class ReaderBlockHandler implements SagaParticipant {
    private static final Logger LOG = LoggerFactory.getLogger(ReaderBlockHandler.class);
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final ReaderBlockRepository blocks;
    private final ReaderRepository readers;
    private final SagaOutboxWriter outbox;
    private final Clock clock;
    public ReaderBlockHandler(DomainContext context, TransactionTemplate transactions, ReaderBlockRepository blocks,
                              ReaderRepository readers, SagaOutboxWriter outbox, Clock clock) {
        this.context = context; this.transactions = transactions; this.blocks = blocks; this.readers = readers;
        this.outbox = outbox; this.clock = clock;
    }
    @Override public boolean handles(String type) {
        return type.equals(SagaEvent.LOAN_LOST_REPORTED) || type.equals(SagaEvent.LOAN_LOSS_REVERTED);
    }
    @Override public void on(SagaEvent event) {
        if (event.type().equals(SagaEvent.LOAN_LOSS_REVERTED)) revert(event); else block(event);
    }

    private void block(SagaEvent event) {
        try {
            transactions.executeWithoutResult(s -> {
                context.lock();
                if (blocks.existsById(event.sagaId())) return;
                if (readers.findByReaderNumber(event.readerNumber()).isEmpty()) throw new IllegalStateException("Reader not found");
                blocks.save(new ReaderBlock(event.sagaId(), event.lendingNumber(), event.readerNumber(), ParticipantStatus.ACTIVE, Instant.now(clock)));
                outbox.append(SagaEvent.READER_BLOCKED, event.sagaId(), event.lendingNumber(), event.isbn(), event.readerNumber(), null);
            });
        } catch (RuntimeException ex) {
            LOG.warn("Reader of saga {} cannot be blocked: {}", event.sagaId(), ex.getMessage());
            transactions.executeWithoutResult(s -> {
                context.lock();
                outbox.append(SagaEvent.READER_BLOCK_FAILED, event.sagaId(), event.lendingNumber(), event.isbn(), event.readerNumber(),
                        "Reader cannot be blocked: " + ex.getMessage());
            });
        }
    }

    private void revert(SagaEvent event) {
        transactions.executeWithoutResult(s -> {
            context.lock();
            blocks.findById(event.sagaId()).ifPresentOrElse(ReaderBlock::revert, () -> blocks.save(
                    new ReaderBlock(event.sagaId(), event.lendingNumber(), event.readerNumber(), ParticipantStatus.REVERTED, Instant.now(clock))));
        });
    }
}
