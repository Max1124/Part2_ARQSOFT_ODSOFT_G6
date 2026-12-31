package pt.psoft.g1.psoftg1.membershipclosure;

import jakarta.persistence.*;
import lombok.*;

/** An account that a closure disabled. The undo enables only these. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DisabledAccount {
    @Id private String processId;
    private long userId;

    public DisabledAccount(String processId, long userId) { this.processId = processId; this.userId = userId; }
}
