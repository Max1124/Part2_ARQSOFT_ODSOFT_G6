package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;
import lombok.*;

/** The index finds the few events that are waiting. Without it, each check reads the whole history. */
@Table(indexes = @Index(name = "outbox_waiting", columnList = "published, revision"))
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DomainOutbox {
    @Id private String id;
    @Column(nullable = false) private long revision;
    @Column(nullable = false) private String routingKey;
    @Lob @Column(nullable = false) private String payload;
    private boolean published;

    public DomainOutbox(DomainEvent event, String payload) {
        this.id = event.eventId();
        this.revision = event.revision();
        this.routingKey = event.owner() + "." + event.kind() + (event.deleted() ? ".deleted.v1" : ".changed.v1");
        this.payload = payload;
    }
    public void confirmed() { published = true; }
}
