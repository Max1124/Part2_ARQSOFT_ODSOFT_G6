package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Saga message written in the same local transaction as the state change it announces. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SagaOutbox {
    public static final String PENDING = "PENDING";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String ABANDONED = "ABANDONED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true) private String eventId;
    @Column(nullable = false) private String type;
    @Column(nullable = false) private String routingKey;
    @Lob @Column(nullable = false) private String payload;
    @Column(nullable = false) private String status = PENDING;
    private int attempts;
    @Column(nullable = false) private Instant nextAttemptAt;

    public SagaOutbox(SagaEvent event, String payload, Instant now) {
        this.eventId = event.eventId();
        this.type = event.type();
        this.routingKey = SagaEvent.routingKey(event.type());
        this.payload = payload;
        this.nextAttemptAt = now;
    }
    public void confirmed() { status = PUBLISHED; }
    public void failed(Instant retryAt) { attempts++; nextAttemptAt = retryAt; }
    public void abandoned() { status = ABANDONED; }
}
