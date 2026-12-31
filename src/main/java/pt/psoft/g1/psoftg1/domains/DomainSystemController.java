package pt.psoft.g1.psoftg1.domains;

import jakarta.annotation.security.RolesAllowed;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController @Profile("domains") @RequestMapping("/api/system")
public class DomainSystemController {
    private final DomainContext context;
    private final DomainStartup startup;
    private final DomainInboxRepository inbox;
    private final DomainOutboxRepository outbox;
    private final JdbcTemplate db;
    public DomainSystemController(DomainContext context, DomainStartup startup, DomainInboxRepository inbox,
                                  DomainOutboxRepository outbox, JdbcTemplate db) {
        this.context = context; this.startup = startup; this.inbox = inbox; this.outbox = outbox; this.db = db;
    }
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.status(startup.ready() ? 200 : 503).body(Map.of("service", context.name(), "ready", startup.ready()));
    }
    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("service", context.name(), "role", context.query() ? "query" : "command", "database", context.name(), "pendingInbox", inbox.countByAppliedFalse(),
                "pendingOutbox", outbox.countByPublishedFalse(), "eventsRecorded", outbox.count(),
                "privateSigningKeyAvailable", new org.springframework.core.io.ClassPathResource("rsa.private.key").exists(),
                "storedCredentialCount", db.queryForObject("select count(*) from t_user where password <> ?", Long.class, "CREDENTIALS_OWNED_BY_USERS_SERVICE"));
    }
    @PostMapping("/replay") @RolesAllowed("ADMIN") @Transactional
    public Map<String, Long> replay() {
        outbox.replay();
        return Map.of("queued", outbox.countByPublishedFalse());
    }
}
