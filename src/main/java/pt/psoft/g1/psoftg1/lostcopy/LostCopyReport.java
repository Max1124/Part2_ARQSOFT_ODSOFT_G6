package pt.psoft.g1.psoftg1.lostcopy;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.StaleObjectStateException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.processes.*;

/**
 * P2-FR3, in LendingC: a librarian reports the loss of the copy of an active loan. Books records the lost copy and Readers
 * blocks the reader. Only when both did it, at the end, the loan is closed as lost. ProcessEngine runs it.
 */
@Service @Profile("lending & domains") @CommandSide
public class LostCopyReport implements ProcessDefinition {
    public static final String TYPE = "lost-copy-report";
    public record Data(String lendingNumber, String isbn, String readerNumber, String commentary) {}

    private final ProcessEngine engine;
    private final DomainContext context;
    private final DomainJournal journal;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final LendingRepository lendings;
    private final LendingLossRepository losses;
    private final ReaderLendingBlockRepository blocks;
    private final Clock clock;
    public LostCopyReport(ProcessEngine engine, DomainContext context, DomainJournal journal, TransactionTemplate transactions,
                          EntityManager entities, LendingRepository lendings, LendingLossRepository losses,
                          ReaderLendingBlockRepository blocks, Clock clock) {
        this.engine = engine; this.context = context; this.journal = journal; this.transactions = transactions;
        this.entities = entities; this.lendings = lendings; this.losses = losses; this.blocks = blocks; this.clock = clock;
    }

    /** Checks the rules and starts. From this moment the loan cannot be returned or renewed, and the reader cannot borrow. */
    public String start(String lendingNumber, long desiredVersion, String commentary) {
        String processId = transactions.execute(status -> {
            context.lock();
            Lending lending = lendings.findByLendingNumber(lendingNumber)
                    .orElseThrow(() -> new NotFoundException(Lending.class, lendingNumber));
            if (lending.getReturnedDate() != null) throw new ConflictException("Lending is not active");
            if (lending.getVersion() != desiredVersion) throw new StaleObjectStateException("Object was already modified by another user", lendingNumber);
            if (underReport(lendingNumber)) throw new ConflictException("A loss report of this lending is already running");
            return engine.create(TYPE, lendingNumber, new Data(lendingNumber, lending.getBook().getIsbn(),
                    lending.getReaderDetails().getReaderNumber(), commentary)).getId();
        });
        engine.advance(processId);
        return processId;
    }

    @Override public String type() { return TYPE; }

    /** The step that can refuse comes first and is the cheapest to undo. */
    @Override public List<Step> steps() {
        return List.of(new Step("books", MarkCopyLostStep.COMMAND), new Step("readers", BlockReaderStep.COMMAND));
    }

    /** Books and Readers did their part. The loan is closed as lost (no fine), and Lending records the loss and the block. */
    @Override public boolean finish(ProcessInstance process) {
        var data = engine.data(process);
        String number = data.path("lendingNumber").asText();
        Lending lending = lendings.findByLendingNumber(number).orElseThrow(() -> new NotFoundException(Lending.class, number));
        if (lending.getReturnedDate() == null) {
            String commentary = data.path("commentary").isNull() ? null : data.path("commentary").asText(null);
            lending.markLost(lending.getVersion(), commentary, LocalDate.now(clock));
            lendings.save(lending);
            entities.flush();
            journal.changed(lending);
        }
        var now = Instant.now(clock);
        String reader = data.path("readerNumber").asText();
        if (!losses.existsById(process.getId())) losses.save(new LendingLoss(process.getId(), number, data.path("isbn").asText(), reader, now));
        if (!blocks.existsById(process.getId())) blocks.save(new ReaderLendingBlock(process.getId(), reader, now));
        return true;
    }

    /** True while a report of this loan is running. */
    public boolean underReport(String lendingNumber) {
        return engine.active(TYPE).stream().anyMatch(p -> p.getSubject().equalsIgnoreCase(lendingNumber));
    }

    /** True while a report of a loan of this reader is running. */
    public boolean runningFor(String readerNumber) {
        return engine.active(TYPE).stream().anyMatch(p -> engine.data(p).path("readerNumber").asText().equals(readerNumber));
    }

    /** True while a report of a loan of this reader is running, or after a copy was lost or the membership was closed. */
    public boolean blocked(String readerNumber) {
        return blocks.existsByReaderNumber(readerNumber) || runningFor(readerNumber);
    }
}
