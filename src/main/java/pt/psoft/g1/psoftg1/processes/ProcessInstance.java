package pt.psoft.g1.psoftg1.processes;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import lombok.*;

/** State of one process, saved in the database of the orchestrator. After a restart, the process continues from here. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProcessInstance {
    @Id private String id;
    @Column(nullable = false) private String type;
    @Column(nullable = false) private String subject;
    @Lob @Column(nullable = false) private String data;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ProcessStatus status;
    /** Position of the step that is being done. */
    private int step;
    /** Positions of the steps whose undo was not confirmed yet. */
    @Column(nullable = false) private String toUndo = "";
    /** How many items each step changed, in the order of the steps. */
    @Column(nullable = false) private String changes = "";
    @Column(length = 1000) private String reason;
    @Column(nullable = false) private Instant requestedAt;
    @Column(nullable = false) private Instant deadline;
    @Column(nullable = false) private Instant nextSendAt;

    public ProcessInstance(String id, String type, String subject, String data, Instant now, Instant deadline) {
        this.id = id; this.type = type; this.subject = subject; this.data = data; this.status = ProcessStatus.RUNNING;
        this.requestedAt = now; this.deadline = deadline; this.nextSendAt = now;
    }

    void sent(Instant next) { nextSendAt = next; }

    void stepDone(int changed, int totalSteps, Instant now) {
        changes = changes.isEmpty() ? String.valueOf(changed) : changes + "," + changed;
        step++;
        nextSendAt = now;
        if (step == totalSteps) status = ProcessStatus.FINISHING;
    }

    /** Undoes the first {@code count} steps, all at the same time: a stopped service does not delay the others. */
    void undo(int count, String why, Instant now) {
        reason = why == null || why.length() <= 1000 ? why : why.substring(0, 1000);
        nextSendAt = now;
        saveToUndo(IntStream.range(0, count).boxed().toList());
    }

    void stepUndone(int position) { saveToUndo(toUndo().stream().filter(p -> p != position).toList()); }

    private void saveToUndo(List<Integer> positions) {
        toUndo = positions.stream().map(String::valueOf).collect(Collectors.joining(","));
        status = positions.isEmpty() ? ProcessStatus.UNDONE : ProcessStatus.UNDOING;
    }

    List<Integer> toUndo() { return numbers(toUndo); }

    void completed() { status = ProcessStatus.COMPLETED; }

    /** Items changed by a step, or 0 if the step was not done. */
    public int changedBy(int position) {
        List<Integer> all = numbers(changes);
        return position < all.size() ? all.get(position) : 0;
    }

    private static List<Integer> numbers(String text) {
        return text.isEmpty() ? List.of() : Arrays.stream(text.split(",")).map(Integer::valueOf).toList();
    }
}
