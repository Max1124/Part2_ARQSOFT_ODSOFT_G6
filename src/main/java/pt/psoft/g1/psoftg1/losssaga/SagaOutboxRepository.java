package pt.psoft.g1.psoftg1.losssaga;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SagaOutboxRepository extends JpaRepository<SagaOutbox, Long> {
    List<SagaOutbox> findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(String status, Instant now);
    long countByStatus(String status);
}
