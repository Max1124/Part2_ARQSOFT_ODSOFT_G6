package pt.psoft.g1.psoftg1.bookmanagement.model;

import static org.junit.jupiter.api.Assertions.assertNull;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

class BookOptionalDescriptionTest {
    @Test
    void missingDescriptionRemainsReadable() {
        var book = new Book("9780132350884", "Clean Code", null, new Genre("Computers"),
                List.of(new Author("Robert Martin", "Author", null)), null);
        assertNull(book.getDescription());
    }
}
