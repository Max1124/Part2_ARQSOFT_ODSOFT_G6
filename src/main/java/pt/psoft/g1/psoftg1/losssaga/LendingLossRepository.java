package pt.psoft.g1.psoftg1.losssaga;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LendingLossRepository extends JpaRepository<LendingLoss, String> {
    Optional<LendingLoss> findFirstByLendingNumberOrderByRequestedAtDesc(String lendingNumber);
    List<LendingLoss> findByStatusAndDeadlineBefore(LossStatus status, Instant now);
    boolean existsByReaderNumberAndStatus(String readerNumber, LossStatus status);
}
