package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.*;

/** Authoritative protection against deletion while a book/reader commits a genre reference. */
@Entity
public class GenreReference {
    @Id private String id;
    private String owner;
    private String aggregateKey;
    private long genreId;
    private long sourceVersion;
}
