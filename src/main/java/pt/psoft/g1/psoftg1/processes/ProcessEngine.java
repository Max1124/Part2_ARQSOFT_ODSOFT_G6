package pt.psoft.g1.psoftg1.processes;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

/**
 * The orchestrator. It runs inside the C of the service that receives the request, saves where the process is, sends one
 * command at a time, and undoes all the steps when one fails or the time ends.
 * Every change of state takes the lock of the service first, so a reply and the clock cannot change it at the same time.
 */
@Service @Profile("domains") @CommandSide
public class ProcessEngine {
    private static final Logger LOG = LoggerFactory.getLogger(ProcessEngine.class);
    private static final Set<ProcessStatus> ACTIVE = EnumSet.of(ProcessStatus.RUNNING, ProcessStatus.FINISHING, ProcessStatus.UNDOING);
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final ProcessInstanceRepository processes;
    private final ProcessPublisher publisher;
    private final ObjectProvider<ProcessDefinition> definitions;
    private final EntityManager entities;
    private final ObjectMapper json;
    private final Clock clock;
    private final Duration timeout;
    private final Duration retry;
    private final long waitMs;

    public ProcessEngine(DomainContext context, TransactionTemplate transactions, ProcessInstanceRepository processes,
                         ProcessPublisher publisher, ObjectProvider<ProcessDefinition> definitions, EntityManager entities,
                         ObjectMapper json, Clock clock,
                         @Value("${lms.saga.timeout-seconds:30}") long timeoutSeconds,
                         @Value("${lms.processes.retry-ms:5000}") long retryMs,
                         @Value("${lms.saga.wait-ms:10000}") long waitMs) {
        this.context = context; this.transactions = transactions; this.processes = processes; this.publisher = publisher;
        this.definitions = definitions; this.entities = entities; this.json = json; this.clock = clock;
        this.timeout = Duration.ofSeconds(timeoutSeconds); this.retry = Duration.ofMillis(retryMs); this.waitMs = waitMs;
    }

    /** Saves a new process. Called inside the transaction that checked the rules, so both are saved or none. */
    public ProcessInstance create(String type, String subject, Object data) {
        try {
            var now = Instant.now(clock);
            return processes.save(new ProcessInstance(UUID.randomUUID().toString(), type, subject,
                    json.writeValueAsString(data), now, now.plus(timeout)));
        } catch (JsonProcessingException ex) { throw new IllegalStateException("Cannot serialize the process data", ex); }
    }

    public List<ProcessInstance> active(String type) {
        return processes.findByStatusIn(ACTIVE).stream().filter(p -> p.getType().equals(type)).toList();
    }

    public Optional<ProcessInstance> latest(String type, String subject) {
        entities.clear();
        return processes.findFirstByTypeAndSubjectIgnoreCaseOrderByRequestedAtDesc(type, subject);
    }

    /** Repeats what has no answer, sees the time limit, and continues after a restart. */
    @Scheduled(fixedDelayString = "${lms.processes.check-ms:250}", initialDelay = 5000)
    public void continueAll() {
        for (var process : processes.findByStatusIn(ACTIVE)) {
            try { advance(process.getId()); }
            catch (RuntimeException ex) { LOG.warn("Process {} waits for the next check: {}", process.getId(), ex.toString()); }
        }
    }

    /** Does the next thing that the process needs. The message is sent after the state is saved. */
    public void advance(String processId) {
        Runnable send = transactions.execute(status -> {
            context.lock();
            var process = processes.findById(processId).orElseThrow();
            if (process.getStatus().isFinal()) return null;
            var definition = definition(process.getType());
            var now = Instant.now(clock);
            if (process.getStatus() == ProcessStatus.FINISHING) {
                if (definition.finish(process)) { process.completed(); LOG.info("Process {} completed", processId); }
                return null;
            }
            if (process.getStatus() == ProcessStatus.RUNNING && now.isAfter(process.getDeadline())) {
                // The service may have done the step without us knowing, so this step is undone too.
                undo(process, process.getStep() + 1, "Timed out waiting for " + definition.steps().get(process.getStep()).service(), now);
            }
            if (process.getNextSendAt().isAfter(now)) return null;
            process.sent(now.plus(retry));
            boolean undoing = process.getStatus() == ProcessStatus.UNDOING;
            var messages = new ArrayList<Runnable>();
            for (int position : undoing ? process.toUndo() : List.of(process.getStep())) {
                var step = definition.steps().get(position);
                var command = new ProcessCommand(1, processId, step.command(), undoing, context.name(), data(process));
                messages.add(() -> publisher.command(step.service(), command));
            }
            return () -> messages.forEach(Runnable::run);
        });
        if (send != null) send.run();
    }

    @RabbitListener(queues = "lms.${domain.name}.replies.v1", concurrency = "1")
    public void receive(Message message) {
        try { onReply(json.readValue(message.getBody(), ProcessReply.class)); }
        catch (java.io.IOException ex) { LOG.error("Reply ignored: it cannot be read"); }
    }

    void onReply(ProcessReply reply) {
        boolean changed = Boolean.TRUE.equals(transactions.execute(status -> {
            context.lock();
            var process = processes.findById(reply.processId()).orElse(null);
            if (process == null) return false;
            var steps = definition(process.getType()).steps();
            int position = steps.stream().map(ProcessDefinition.Step::command).toList().indexOf(reply.command());
            if (process.getStatus() == ProcessStatus.UNDOING && reply.undo() && process.toUndo().contains(position)) {
                process.stepUndone(position);
                return false; // the undo of the others was already sent
            }
            if (process.getStatus() != ProcessStatus.RUNNING || reply.undo() || position != process.getStep()) return false; // late or repeated
            var now = Instant.now(clock);
            if (reply.done()) process.stepDone(reply.changed(), steps.size(), now);
            else undo(process, position, reply.reason(), now); // a refused step changed nothing, so only the previous ones
            return true;
        }));
        if (changed) advance(reply.processId());
    }

    private static void undo(ProcessInstance process, int steps, String reason, Instant now) {
        LOG.warn("Process {} is being undone: {}", process.getId(), reason);
        process.undo(steps, reason, now);
    }

    /** Waits for the end up to {@code lms.saga.wait-ms}, and returns the state in both cases. */
    public ProcessInstance awaitOutcome(String processId) {
        long until = System.currentTimeMillis() + waitMs;
        var process = current(processId);
        while (!process.getStatus().isFinal() && System.currentTimeMillis() < until) {
            try { Thread.sleep(50); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
            process = current(processId);
        }
        return process;
    }

    private ProcessInstance current(String processId) {
        entities.clear(); // the request would otherwise keep seeing the state that it read first
        return processes.findById(processId).orElseThrow(() -> new NotFoundException(ProcessInstance.class, processId));
    }

    public JsonNode data(ProcessInstance process) {
        try { return json.readTree(process.getData()); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Stored process cannot be read", ex); }
    }

    private ProcessDefinition definition(String type) {
        return definitions.stream().filter(d -> d.type().equals(type)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Unknown process: " + type));
    }
}
