package pt.psoft.g1.psoftg1.lostcopy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.processes.ProcessStep;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

/** SUT: the steps run by Books and Readers. Repositories are doubles. */
class LostCopyStepsTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC);
    private final ObjectMapper json = new ObjectMapper();
    private final BookRepository books = mock(BookRepository.class);
    private final LostCopyRepository copies = mock(LostCopyRepository.class);
    private final ReaderRepository readers = mock(ReaderRepository.class);
    private final ReaderBlockRepository blocks = mock(ReaderBlockRepository.class);
    private final MarkCopyLostStep markCopy = new MarkCopyLostStep(books, copies, CLOCK);
    private final BlockReaderStep blockReader = new BlockReaderStep(readers, blocks, CLOCK);
    private final com.fasterxml.jackson.databind.JsonNode data = json.createObjectNode().put("lendingNumber", "2026/1").put("isbn", "978").put("readerNumber", "R-1");

    @Test
    void markCopyLostRecordsTheCopyOfAnExistingBook() {
        when(books.findByIsbn("978")).thenReturn(Optional.of(mock(Book.class)));
        assertEquals(1, markCopy.apply("p-1", data));
        var saved = ArgumentCaptor.forClass(LostCopy.class);
        verify(copies).save(saved.capture());
        assertEquals("p-1", saved.getValue().getProcessId());
        assertEquals("978", saved.getValue().getIsbn());
    }

    @Test
    void markCopyLostRefusesAnUnknownBookAndSavesNothing() {
        when(books.findByIsbn("978")).thenReturn(Optional.empty());
        assertThrows(ProcessStep.Refused.class, () -> markCopy.apply("p-1", data));
        verify(copies, never()).save(any());
    }

    @Test
    void markCopyLostUndoRemovesOnlyItsOwnRecord() {
        var copy = new LostCopy("p-1", "2026/1", "978", CLOCK.instant());
        when(copies.findById("p-1")).thenReturn(Optional.of(copy));
        markCopy.undo("p-1", data);
        verify(copies).delete(copy);
        markCopy.undo("p-2", data); // nothing to undo: it is safe to repeat
        verify(copies, times(1)).delete(any());
    }

    @Test
    void blockReaderBlocksAnExistingReader() {
        when(readers.findByReaderNumber("R-1")).thenReturn(Optional.of(mock(ReaderDetails.class)));
        assertEquals(1, blockReader.apply("p-1", data));
        var saved = ArgumentCaptor.forClass(ReaderBlock.class);
        verify(blocks).save(saved.capture());
        assertEquals("R-1", saved.getValue().getReaderNumber());
    }

    @Test
    void blockReaderRefusesAnUnknownReader() {
        when(readers.findByReaderNumber("R-1")).thenReturn(Optional.empty());
        assertThrows(ProcessStep.Refused.class, () -> blockReader.apply("p-1", data));
        verify(blocks, never()).save(any());
    }

    @Test
    void blockReaderUndoRemovesTheBlock() {
        var block = new ReaderBlock("p-1", "2026/1", "R-1", CLOCK.instant());
        when(blocks.findById("p-1")).thenReturn(Optional.of(block));
        blockReader.undo("p-1", data);
        verify(blocks).delete(block);
    }
}
