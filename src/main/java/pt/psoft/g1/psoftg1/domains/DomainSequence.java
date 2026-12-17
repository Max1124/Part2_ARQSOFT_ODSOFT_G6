package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;

/** A per-service lock also serializes number allocation in the existing reader/lending rules. */
@Entity
public class DomainSequence {
    @Id private long id;
    private long nextValue;
}
