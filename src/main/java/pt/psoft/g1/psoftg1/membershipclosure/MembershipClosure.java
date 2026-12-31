package pt.psoft.g1.psoftg1.membershipclosure;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.*;
import pt.psoft.g1.psoftg1.processes.*;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

/**
 * P2-FR2, in ReadersC: closes the membership of a reader. Lending comes first, because it is the one that can refuse.
 * The saved process is the state of the membership: closing while it is active, and closed when it is completed.
 */
@Service @Profile("readers & domains") @CommandSide
public class MembershipClosure implements ProcessDefinition {
    public static final String TYPE = "membership-closure";
    public record Data(String readerNumber, long userId) {}

    private final ProcessEngine engine;
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final ReaderRepository readers;
    public MembershipClosure(ProcessEngine engine, DomainContext context, TransactionTemplate transactions, ReaderRepository readers) {
        this.engine = engine; this.context = context; this.transactions = transactions; this.readers = readers;
    }

    /** Checks the rules and starts. An attempt that was undone can be repeated. */
    public String start(String readerNumber) {
        String processId = transactions.execute(status -> {
            context.lock();
            engine.latest(TYPE, readerNumber).map(ProcessInstance::getStatus).ifPresent(previous -> {
                if (previous == ProcessStatus.COMPLETED) throw new ConflictException("The membership is already closed");
                if (!previous.isFinal()) throw new ConflictException("The membership is already being closed");
            });
            var reader = readers.findByReaderNumber(readerNumber)
                    .orElseThrow(() -> new NotFoundException("Reader not found: " + readerNumber));
            return engine.create(TYPE, readerNumber, new Data(readerNumber, reader.getReader().getId())).getId();
        });
        engine.advance(processId);
        return processId;
    }

    @Override public String type() { return TYPE; }

    @Override public List<Step> steps() {
        return List.of(new Step("lending", BlockReaderStep.COMMAND), new Step("users", DisableAccountStep.COMMAND));
    }

    /** Nothing else to change in Readers: the profile stays, because the loan history refers to it. */
    @Override public boolean finish(ProcessInstance process) { return true; }
}
