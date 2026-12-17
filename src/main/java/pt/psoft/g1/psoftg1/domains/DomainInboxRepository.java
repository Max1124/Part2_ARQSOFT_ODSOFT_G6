package pt.psoft.g1.psoftg1.domains;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DomainInboxRepository extends JpaRepository<DomainInbox, String> {
    List<DomainInbox> findAllByAppliedFalseOrderByReceivedAtAsc();
    long countByAppliedFalse();
}
