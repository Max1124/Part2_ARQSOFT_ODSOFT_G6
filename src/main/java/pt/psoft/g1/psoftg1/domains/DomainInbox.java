package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;
import lombok.*;

/** The index finds the few events that are waiting. Without it, each check reads the whole history. */
@Table(indexes = @Index(name = "inbox_waiting", columnList = "applied, receivedAt"))
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DomainInbox {
    @Id private String id;
    @Lob @Column(nullable = false) private String payload;
    private boolean applied;
    private long receivedAt;
    public DomainInbox(String id, String payload) {
        this.id = id;
        this.payload = payload;
        this.receivedAt = System.currentTimeMillis();
    }
    public void applied() { this.applied = true; }
}
