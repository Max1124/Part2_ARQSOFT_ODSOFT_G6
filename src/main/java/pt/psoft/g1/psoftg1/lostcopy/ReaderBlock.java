package pt.psoft.g1.psoftg1.lostcopy;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Readers' record that a reader is blocked from new loans because of a lost copy. Removed if the process is undone. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = @Index(columnList = "readerNumber"))
public class ReaderBlock {
    @Id private String processId;
    @Column(nullable = false) private String lendingNumber;
    @Column(nullable = false) private String readerNumber;
    @Column(nullable = false) private Instant recordedAt;

    public ReaderBlock(String processId, String lendingNumber, String readerNumber, Instant recordedAt) {
        this.processId = processId; this.lendingNumber = lendingNumber; this.readerNumber = readerNumber; this.recordedAt = recordedAt;
    }
}
