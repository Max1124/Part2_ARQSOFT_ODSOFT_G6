package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Lending's local copy of "this reader may not start new loans". Created by a loss or by the closure of a
 * membership (P2-FR2), and removed when that process is undone. {@code sagaId} is the id of the process. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = @Index(columnList = "readerNumber"))
public class ReaderLendingBlock {
    @Id private String sagaId;
    @Column(nullable = false) private String readerNumber;
    @Column(nullable = false) private Instant since;

    public ReaderLendingBlock(String sagaId, String readerNumber, Instant since) {
        this.sagaId = sagaId; this.readerNumber = readerNumber; this.since = since;
    }
}
