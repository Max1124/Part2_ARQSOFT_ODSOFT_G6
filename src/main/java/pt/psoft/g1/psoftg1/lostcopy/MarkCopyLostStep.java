package pt.psoft.g1.psoftg1.lostcopy;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.domains.CommandSide;
import pt.psoft.g1.psoftg1.processes.ProcessStep;

/** Step of BooksC: records that the copy of the loan was lost. It refuses if the book does not exist. */
@Service @Profile("books & domains") @CommandSide
public class MarkCopyLostStep implements ProcessStep {
    public static final String COMMAND = "MarkCopyLost";
    private final BookRepository books;
    private final LostCopyRepository copies;
    private final Clock clock;
    public MarkCopyLostStep(BookRepository books, LostCopyRepository copies, Clock clock) {
        this.books = books; this.copies = copies; this.clock = clock;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        String isbn = data.path("isbn").asText();
        if (books.findByIsbn(isbn).isEmpty()) throw new Refused("Book not found: " + isbn);
        copies.save(new LostCopy(processId, data.path("lendingNumber").asText(), isbn, Instant.now(clock)));
        return 1;
    }

    @Override public void undo(String processId, JsonNode data) {
        copies.findById(processId).ifPresent(copies::delete);
    }
}
