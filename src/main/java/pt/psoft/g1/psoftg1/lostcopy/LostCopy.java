package pt.psoft.g1.psoftg1.lostcopy;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Books' record that the copy lent in a loan was lost. Removed if the process is undone. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = @Index(columnList = "isbn"))
public class LostCopy {
    @Id private String processId;
    @Column(nullable = false) private String lendingNumber;
    @Column(nullable = false) private String isbn;
    @Column(nullable = false) private Instant recordedAt;

    public LostCopy(String processId, String lendingNumber, String isbn, Instant recordedAt) {
        this.processId = processId; this.lendingNumber = lendingNumber; this.isbn = isbn; this.recordedAt = recordedAt;
    }
}
