package pt.psoft.g1.psoftg1.genreconsolidation;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangedBookOrReaderRepository extends JpaRepository<ChangedBookOrReader, Long> {
    List<ChangedBookOrReader> findByProcessId(String processId);
}
