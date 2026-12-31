package pt.psoft.g1.psoftg1.genreconsolidation;

import jakarta.persistence.*;
import lombok.*;

/** A book or a reader that a consolidation changed. The undo returns these, and never the ones that already had the target. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChangedBookOrReader {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String processId;
    /** Number of the book, in BooksC, or of the reader, in ReadersC. */
    private long itemId;
    /** Only for readers: already had the target too, so the undo must keep it. */
    private boolean hadTarget;

    public ChangedBookOrReader(String processId, long itemId, boolean hadTarget) {
        this.processId = processId; this.itemId = itemId; this.hadTarget = hadTarget;
    }
}
