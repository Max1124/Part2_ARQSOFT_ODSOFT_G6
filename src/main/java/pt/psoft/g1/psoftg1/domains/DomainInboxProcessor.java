package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service @Profile("domains")
public class DomainInboxProcessor {
    private static final Logger LOG = LoggerFactory.getLogger(DomainInboxProcessor.class);
    private final DomainInboxRepository inbox;
    private final DomainContext context;
    private final DomainSnapshots snapshots;
    private final TransactionTemplate transactions;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public DomainInboxProcessor(DomainInboxRepository inbox, DomainContext context, DomainSnapshots snapshots,
                               TransactionTemplate transactions, JdbcTemplate db, ObjectMapper json) {
        this.inbox = inbox; this.context = context; this.snapshots = snapshots;
        this.transactions = transactions; this.db = db; this.json = json;
    }
    @Scheduled(fixedDelayString = "${lms.events.apply-ms:250}", initialDelay = 5000)
    public void process() {
        for (var candidate : inbox.findAllByAppliedFalseOrderByReceivedAtAsc()) {
            try {
                transactions.executeWithoutResult(status -> {
                    context.lock();
                    var entry = inbox.findById(candidate.getId()).orElseThrow();
                    try {
                        var event = json.readValue(entry.getPayload(), DomainEvent.class);
                        String key = event.owner() + ":" + event.kind() + ":" + event.aggregateId();
                        var previous = db.queryForList("select revision from domain_offset where id=?", Long.class, key);
                        if (!previous.isEmpty() && previous.get(0) >= event.revision()) { entry.applied(); return; }
                        if (snapshots.apply(event)) {
                            db.update("merge into domain_offset(id,revision) key(id) values(?,?)", key, event.revision());
                            entry.applied();
                        }
                    } catch (java.io.IOException ex) { throw new IllegalStateException("Stored event cannot be decoded", ex); }
                });
            } catch (RuntimeException ex) {
                LOG.warn("Inbox event {} awaits retry: {}", candidate.getId(), ex.getClass().getSimpleName());
            }
        }
    }
}
