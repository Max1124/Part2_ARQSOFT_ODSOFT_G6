package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Books' record that the copy lent in a loan was lost. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LostCopy {
    @Id private String sagaId;
    @Column(nullable = false) private String lendingNumber;
    private String isbn;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ParticipantStatus status;
    @Column(nullable = false) private Instant recordedAt;

    public LostCopy(String sagaId, String lendingNumber, String isbn, ParticipantStatus status, Instant at) {
        this.sagaId = sagaId; this.lendingNumber = lendingNumber; this.isbn = isbn; this.status = status; this.recordedAt = at;
    }
    public void revert() { status = ParticipantStatus.REVERTED; }
}
