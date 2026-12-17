package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;

@Entity
public class DomainOffset {
    @Id private String id;
    private long revision;
}
