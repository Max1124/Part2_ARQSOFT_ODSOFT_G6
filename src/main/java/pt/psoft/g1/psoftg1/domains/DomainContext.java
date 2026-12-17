package pt.psoft.g1.psoftg1.domains;

import jakarta.annotation.PostConstruct;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component @Profile("domains") @DependsOn("entityManagerFactory")
public class DomainContext {
    public static final List<String> SERVICES = List.of("users", "authors", "genres", "books", "readers", "lending");
    private final String name;
    private final JdbcTemplate db;
    public DomainContext(@Value("${domain.name}") String name, JdbcTemplate db) {
        if (!SERVICES.contains(name)) throw new IllegalArgumentException("Unknown domain service");
        this.name = name;
        this.db = db;
    }
    @PostConstruct
    void initialize() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists "
                + "(select 1 from domain_sequence where id=1)");
    }
    public String name() { return name; }
    public void lock() { db.queryForObject("select next_value from domain_sequence where id=1 for update", Long.class); }
    public long nextRevision() {
        lock();
        db.update("update domain_sequence set next_value=next_value+1 where id=1");
        return db.queryForObject("select next_value from domain_sequence where id=1", Long.class);
    }
}
