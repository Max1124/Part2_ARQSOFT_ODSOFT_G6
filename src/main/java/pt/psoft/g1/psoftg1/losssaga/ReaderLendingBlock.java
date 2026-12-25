package pt.psoft.g1.psoftg1.losssaga;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** Lending's local copy of "this reader may not start new loans". Created with the loss, removed on rollback. */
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
