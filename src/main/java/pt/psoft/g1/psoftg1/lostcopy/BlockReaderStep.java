package pt.psoft.g1.psoftg1.lostcopy;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.processes.ProcessStep;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

/** Step of ReadersC: blocks the reader from new loans. It refuses if the reader does not exist. */
@Service @Profile("readers & domains") @CommandSide
public class BlockReaderStep implements ProcessStep {
    public static final String COMMAND = "BlockReader";
    private final ReaderRepository readers;
    private final ReaderBlockRepository blocks;
    private final Clock clock;
    public BlockReaderStep(ReaderRepository readers, ReaderBlockRepository blocks, Clock clock) {
        this.readers = readers; this.blocks = blocks; this.clock = clock;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        String reader = data.path("readerNumber").asText();
        if (readers.findByReaderNumber(reader).isEmpty()) throw new Refused("Reader not found: " + reader);
        blocks.save(new ReaderBlock(processId, data.path("lendingNumber").asText(), reader, Instant.now(clock)));
        return 1;
    }

    @Override public void undo(String processId, JsonNode data) {
        blocks.findById(processId).ifPresent(blocks::delete);
    }
}
