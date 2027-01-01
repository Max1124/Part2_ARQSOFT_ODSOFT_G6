package pt.psoft.g1.psoftg1.lostcopy;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Lending's record that the copy of a loan was lost. Written when the report is completed. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = {@Index(columnList = "lendingNumber"), @Index(columnList = "isbn")})
public class LendingLoss {
    @Id private String processId;
    @Column(nullable = false) private String lendingNumber;
    @Column(nullable = false) private String isbn;
    @Column(nullable = false) private String readerNumber;
    @Column(nullable = false) private Instant lostAt;

    public LendingLoss(String processId, String lendingNumber, String isbn, String readerNumber, Instant lostAt) {
        this.processId = processId; this.lendingNumber = lendingNumber; this.isbn = isbn;
        this.readerNumber = readerNumber; this.lostAt = lostAt;
    }
}
