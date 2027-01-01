package pt.psoft.g1.psoftg1.membershipclosure;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lostcopy.LostCopyReport;
import pt.psoft.g1.psoftg1.lostcopy.ReaderLendingBlock;
import pt.psoft.g1.psoftg1.lostcopy.ReaderLendingBlockRepository;
import pt.psoft.g1.psoftg1.processes.ProcessStep;

/**
 * Step of LendingC: checks that the reader has no active loans and blocks new ones. Both are in one transaction with the
 * lock of the service, so a loan cannot be created between them. The loan history is never changed.
 */
@Service @Profile("lending & domains") @CommandSide
public class BlockReaderStep implements ProcessStep {
    public static final String COMMAND = "BlockReader";
    private final LendingRepository lendings;
    private final LostCopyReport lostCopies;
    private final ReaderLendingBlockRepository blocks;
    private final Clock clock;
    public BlockReaderStep(LendingRepository lendings, LostCopyReport lostCopies, ReaderLendingBlockRepository blocks, Clock clock) {
        this.lendings = lendings; this.lostCopies = lostCopies; this.blocks = blocks; this.clock = clock;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        String reader = data.path("readerNumber").asText();
        int active = lendings.listOutstandingByReaderNumber(reader).size();
        if (active > 0) throw new Refused("The reader has active loans: " + active);
        // If the report of the lost copy is undone, its loan becomes active again.
        if (lostCopies.runningFor(reader)) throw new NotReady("A lost copy of the reader is still being reported");
        blocks.save(new ReaderLendingBlock(processId, reader, Instant.now(clock)));
        return 1;
    }

    /** Removes only the block of this process. A block because of a lost copy stays. */
    @Override public void undo(String processId, JsonNode data) { blocks.deleteById(processId); }
}
