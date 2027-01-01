package pt.psoft.g1.psoftg1.lostcopy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.nio.file.Files;
import java.time.Clock;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.processes.ProcessStep;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

/**
 * Consumer-driven contract of the commands. Each file is written by the service that receives the command and lists the
 * fields it needs. The provider side checks that LendingC sends them; the consumer side checks that the step works with the example.
 */
class LostCopyContractTest {
    private static final File DIR = new File("src/test/resources/contracts/lostcopy");
    private final ObjectMapper json = new ObjectMapper();

    static Stream<Arguments> contracts() throws Exception {
        var files = DIR.listFiles((d, name) -> name.endsWith(".json"));
        assertNotNull(files, "contract folder is missing");
        assertEquals(2, files.length, "one contract per command");
        var mapper = new ObjectMapper();
        return Arrays.stream(files).sorted().map(f -> {
            try { return Arguments.of(f.getName(), mapper.readTree(Files.readString(f.toPath()))); }
            catch (Exception ex) { throw new IllegalStateException(ex); }
        });
    }

    @ParameterizedTest(name = "{0}: LendingC sends what the consumer needs")
    @MethodSource("contracts")
    void providerSendsTheRequiredFields(String file, JsonNode contract) {
        var sent = json.valueToTree(new LostCopyReport.Data("2026/1", "9782826012092", "READER-1", "water damage"));
        for (var field : contract.get("required")) assertTrue(sent.hasNonNull(field.asText()), file + " needs " + field.asText());
    }

    @ParameterizedTest(name = "{0}: the consumer accepts the example")
    @MethodSource("contracts")
    void consumerAcceptsTheExample(String file, JsonNode contract) {
        var example = contract.get("example");
        for (var field : contract.get("required")) assertTrue(example.hasNonNull(field.asText()), file + " example lacks " + field.asText());
        ProcessStep step = switch (contract.get("consumer").asText()) {
            case "books" -> {
                var books = mock(BookRepository.class);
                when(books.findByIsbn(any())).thenReturn(Optional.of(mock(Book.class)));
                yield new MarkCopyLostStep(books, mock(LostCopyRepository.class), Clock.systemUTC());
            }
            default -> {
                var readers = mock(pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository.class);
                when(readers.findByReaderNumber(any())).thenReturn(Optional.of(mock(ReaderDetails.class)));
                yield new BlockReaderStep(readers, mock(ReaderBlockRepository.class), Clock.systemUTC());
            }
        };
        assertEquals(contract.get("command").asText(), step.command());
        assertEquals(1, step.apply("p-1", example));
    }
}
