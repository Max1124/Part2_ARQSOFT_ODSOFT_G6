package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Lending's state of one loss-report attempt. Every change happens under the service lock. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = @Index(columnList = "lendingNumber"))
public class LendingLoss {
    @Id private String sagaId;
    @Column(nullable = false) private String lendingNumber;
    @Column(nullable = false) private String isbn;
    @Column(nullable = false) private String readerNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private LossStatus status = LossStatus.REQUESTED;
    private boolean copyMarked;
    private boolean readerBlocked;
    @Column(length = 512) private String reason;
    @Column(nullable = false) private Instant requestedAt;
    @Column(nullable = false) private Instant deadline;

    public LendingLoss(String sagaId, String lendingNumber, String isbn, String readerNumber, Instant requestedAt, Instant deadline) {
        this.sagaId = sagaId; this.lendingNumber = lendingNumber; this.isbn = isbn; this.readerNumber = readerNumber;
        this.requestedAt = requestedAt; this.deadline = deadline;
    }
    public boolean pending() { return status == LossStatus.REQUESTED; }
    public void copyMarked() { copyMarked = true; completeIfConfirmed(); }
    public void readerBlocked() { readerBlocked = true; completeIfConfirmed(); }
    private void completeIfConfirmed() { if (pending() && copyMarked && readerBlocked) status = LossStatus.COMPLETED; }
    public void compensated(String why) {
        status = LossStatus.COMPENSATED;
        reason = why == null ? null : why.substring(0, Math.min(why.length(), 512));
    }
}
