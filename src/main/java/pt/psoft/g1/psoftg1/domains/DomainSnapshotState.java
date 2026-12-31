package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;
import lombok.*;

/** The services whose history this Q already received. It is stored, so a restart does not ask for it again. */
@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DomainSnapshotState {
    @Id private String owner;
    public DomainSnapshotState(String owner) { this.owner = owner; }
}
