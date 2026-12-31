package pt.psoft.g1.psoftg1.processes;

import jakarta.persistence.*;
import lombok.*;

/** What this service already did in a process. It makes a repeated command harmless. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StepRecord {
    public enum State { DONE, REFUSED, UNDONE }

    @Id private String id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private State state;
    private int changed;
    @Column(length = 1000) private String reason;

    public StepRecord(String id, State state, int changed, String reason) {
        this.id = id; this.state = state; this.changed = changed; this.reason = reason;
    }
    public static String id(String processId, String command) { return processId + ":" + command; }
    public void undone() { state = State.UNDONE; }
}
