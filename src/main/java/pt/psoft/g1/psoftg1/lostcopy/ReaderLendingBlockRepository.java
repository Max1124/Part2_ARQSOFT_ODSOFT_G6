package pt.psoft.g1.psoftg1.lostcopy;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReaderLendingBlockRepository extends JpaRepository<ReaderLendingBlock, String> {
    boolean existsByReaderNumber(String readerNumber);
}
