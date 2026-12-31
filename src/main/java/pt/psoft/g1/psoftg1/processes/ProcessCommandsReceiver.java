package pt.psoft.g1.psoftg1.processes;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.slf4j.*;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.*;

/** Side of the service that receives orders: does or undoes its step once, and always replies the same to a repeated command. */
@Service @Profile("domains") @CommandSide
public class ProcessCommandsReceiver {
    private static final Logger LOG = LoggerFactory.getLogger(ProcessCommandsReceiver.class);
    private final ObjectMapper json;
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final StepRecordRepository records;
    private final ProcessPublisher publisher;
    private final List<ProcessStep> steps;
    public ProcessCommandsReceiver(ObjectMapper json, DomainContext context, TransactionTemplate transactions,
                                   StepRecordRepository records, ProcessPublisher publisher, List<ProcessStep> steps) {
        this.json = json; this.context = context; this.transactions = transactions; this.records = records;
        this.publisher = publisher; this.steps = steps;
    }

    @RabbitListener(queues = "lms.${domain.name}.commands.v1", concurrency = "1")
    public void receive(Message message) {
        ProcessCommand command;
        try { command = json.readValue(message.getBody(), ProcessCommand.class); }
        catch (java.io.IOException ex) { LOG.error("Command ignored: it cannot be read"); return; }
        var step = steps.stream().filter(s -> s.command().equals(command.command())).findFirst();
        if (!command.valid() || step.isEmpty()) { LOG.error("Command ignored: {} does not exist in {}", command.command(), context.name()); return; }
        execute(command, step.get()).ifPresent(reply -> publisher.reply(command.replyTo(), reply));
    }

    Optional<ProcessReply> execute(ProcessCommand command, ProcessStep step) {
        String id = StepRecord.id(command.processId(), command.command());
        try {
            return transactions.execute(status -> {
                context.lock();
                var previous = records.findById(id).orElse(null);
                return command.undo() ? undo(command, step, id, previous) : apply(command, step, id, previous);
            });
        } catch (ProcessStep.Refused ex) {
            // The transaction of the step was cancelled, so nothing changed. Only the refusal is saved.
            LOG.warn("Step {} refused: {}", id, ex.getMessage());
            transactions.executeWithoutResult(status -> {
                context.lock();
                records.save(new StepRecord(id, StepRecord.State.REFUSED, 0, ex.getMessage()));
            });
            return Optional.of(reply(command, false, 0, ex.getMessage()));
        } catch (RuntimeException ex) {
            // No reply: the orchestrator repeats the command, and undoes the process when the time ends.
            LOG.warn("Step {} not done yet: {}", id, ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<ProcessReply> apply(ProcessCommand command, ProcessStep step, String id, StepRecord previous) {
        if (previous == null) {
            int changed = step.apply(command.processId(), command.data());
            records.save(new StepRecord(id, StepRecord.State.DONE, changed, null));
            return Optional.of(reply(command, true, changed, null));
        }
        return switch (previous.getState()) {
            case DONE -> Optional.of(reply(command, true, previous.getChanged(), null));
            case REFUSED -> Optional.of(reply(command, false, 0, previous.getReason()));
            case UNDONE -> Optional.empty(); // late command of a process that was already undone
        };
    }

    private Optional<ProcessReply> undo(ProcessCommand command, ProcessStep step, String id, StepRecord previous) {
        // Without a record, the undo arrived first. It is saved, so the command has no effect if it arrives later.
        if (previous == null) records.save(new StepRecord(id, StepRecord.State.UNDONE, 0, null));
        else {
            if (previous.getState() == StepRecord.State.DONE) step.undo(command.processId(), command.data());
            previous.undone();
        }
        return Optional.of(reply(command, true, 0, null));
    }

    private static ProcessReply reply(ProcessCommand command, boolean done, int changed, String reason) {
        return new ProcessReply(1, command.processId(), command.command(), command.undo(), done, changed, reason);
    }
}
