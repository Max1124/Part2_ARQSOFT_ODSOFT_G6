package pt.psoft.g1.psoftg1.lostcopy;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Lending's own record that a reader may not start new loans, because a copy of the reader was lost. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = @Index(columnList = "readerNumber"))
public class ReaderLendingBlock {
    @Id private String processId;
    @Column(nullable = false) private String readerNumber;
    @Column(nullable = false) private Instant since;

    public ReaderLendingBlock(String processId, String readerNumber, Instant since) {
        this.processId = processId; this.readerNumber = readerNumber; this.since = since;
    }
}
