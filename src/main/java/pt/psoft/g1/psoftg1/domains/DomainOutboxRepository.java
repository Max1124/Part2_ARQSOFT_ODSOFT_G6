package pt.psoft.g1.psoftg1.domains;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DomainOutboxRepository extends JpaRepository<DomainOutbox, String> {
    List<DomainOutbox> findTop50ByPublishedFalseOrderByRevisionAsc();
    long countByPublishedFalse();
    @Modifying @Query("update DomainOutbox e set e.published = false")
    void replay();
}
