package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Readers' record that a reader is blocked from new loans because of a lost copy. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReaderBlock {
    @Id private String sagaId;
    @Column(nullable = false) private String lendingNumber;
    private String readerNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ParticipantStatus status;
    @Column(nullable = false) private Instant recordedAt;

    public ReaderBlock(String sagaId, String lendingNumber, String readerNumber, ParticipantStatus status, Instant at) {
        this.sagaId = sagaId; this.lendingNumber = lendingNumber; this.readerNumber = readerNumber; this.status = status; this.recordedAt = at;
    }
    public void revert() { status = ParticipantStatus.REVERTED; }
}
