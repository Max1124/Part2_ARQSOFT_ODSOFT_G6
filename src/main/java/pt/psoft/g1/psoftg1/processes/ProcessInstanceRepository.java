package pt.psoft.g1.psoftg1.processes;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessInstanceRepository extends JpaRepository<ProcessInstance, String> {
    List<ProcessInstance> findByStatusIn(Collection<ProcessStatus> statuses);
    Optional<ProcessInstance> findFirstByTypeAndSubjectIgnoreCaseOrderByRequestedAtDesc(String type, String subject);
}
