package pt.psoft.g1.psoftg1.domains;

import jakarta.annotation.PostConstruct;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Identity of this process: the service (books), its role (command or query) and the number of the instance. */
@Component @Profile("domains") @DependsOn("entityManagerFactory")
public class DomainContext {
    public static final List<String> SERVICES = List.of("users", "authors", "genres", "books", "readers", "lending");
    private final String name;
    private final boolean query;
    private final String instance;
    private final JdbcTemplate db;
    public DomainContext(@Value("${domain.name}") String name, @Value("${domain.role}") String role,
                         @Value("${domain.instance:1}") String instance, JdbcTemplate db) {
        if (!SERVICES.contains(name)) throw new IllegalArgumentException("Unknown domain service");
        if (!List.of("command", "query").contains(role)) throw new IllegalArgumentException("LMS_ROLE must be command or query");
        if (!instance.matches("[A-Za-z0-9-]{1,40}")) throw new IllegalArgumentException("Invalid LMS_INSTANCE");
        this.name = name;
        this.query = role.equals("query");
        this.instance = instance;
        this.db = db;
    }
    @PostConstruct
    void initialize() {
        db.update("insert into domain_sequence(id,next_value) select 1,0 where not exists "
                + "(select 1 from domain_sequence where id=1)");
    }
    public String name() { return name; }
    public boolean query() { return query; }
    /** For people: books-c, books-q1. */
    public String label() { return name + (query ? "-q" + instance : "-c"); }
    /** C and Q never share a queue: each one must receive every event it needs. */
    public String eventsQueue() { return query ? queryQueue(name, instance) : "lms." + name + ".events.v1"; }
    static String queryQueue(String service, String instance) { return "lms." + service + ".query." + instance + ".v1"; }
    public void lock() { db.queryForObject("select next_value from domain_sequence where id=1 for update", Long.class); }
    public long nextRevision() {
        lock();
        db.update("update domain_sequence set next_value=next_value+1 where id=1");
        return db.queryForObject("select next_value from domain_sequence where id=1", Long.class);
    }
}
