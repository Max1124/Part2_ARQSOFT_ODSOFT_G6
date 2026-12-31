package pt.psoft.g1.psoftg1.domains;

import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import pt.psoft.g1.psoftg1.authormanagement.services.*;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreService;
import pt.psoft.g1.psoftg1.shared.services.ForbiddenNameService;
import pt.psoft.g1.psoftg1.usermanagement.model.*;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

@Component @Profile("domains")
public class DomainStartup implements CommandLineRunner {
    private final DomainContext context;
    private final TransactionTemplate transactions;
    private final UserRepository users;
    private final DomainJournal journal;
    private final EntityManager entities;
    private final ForbiddenNameService forbiddenNames;
    private final AuthorService authors;
    private final GenreService genres;
    private final boolean demo;
    private final String librarianPassword;
    private final String adminPassword;
    private final DomainInboxRepository inbox;
    private final DomainSnapshotStateRepository received;
    private volatile boolean started;
    private volatile boolean ready;
    public DomainStartup(DomainContext context, TransactionTemplate transactions, UserRepository users,
            DomainJournal journal, EntityManager entities, ForbiddenNameService forbiddenNames, AuthorService authors,
            GenreService genres, DomainInboxRepository inbox, DomainSnapshotStateRepository received, @Value("${domain.demo:false}") boolean demo,
            @Value("${domain.librarian-password}") String librarianPassword, @Value("${domain.admin-password}") String adminPassword) {
        this.context = context; this.transactions = transactions; this.users = users; this.journal = journal;
        this.entities = entities; this.forbiddenNames = forbiddenNames; this.authors = authors; this.genres = genres; this.inbox = inbox; this.received = received;
        this.demo = demo; this.librarianPassword = librarianPassword; this.adminPassword = adminPassword;
    }
    /** C is ready when it started. Q also needs the history of all services, applied once. */
    public boolean ready() {
        if (!ready) ready = started && (!context.query()
                || received.count() == DomainContext.SERVICES.size() && inbox.countByAppliedFalse() == 0);
        return ready;
    }
    @Override public void run(String... args) {
        if (context.query()) { started = true; return; } // the data of a Q comes only from events
        transactions.executeWithoutResult(status -> {
            context.lock();
            forbiddenNames.loadDataFromFile("forbiddenNames.txt");
            if (context.name().equals("users")) {
                seedUser("demo@example.com", librarianPassword, false);
                seedUser("admin@example.com", adminPassword, true);
            }
            if (demo && context.name().equals("authors") && authors.findByName("Robert C. Martin").isEmpty()) {
                var request = new CreateAuthorRequest();
                request.setName("Robert C. Martin"); request.setBio("Author of Clean Code.");
                authors.create(request);
            }
            if (demo && context.name().equals("genres") && genres.findByString("Computers").isEmpty()) genres.create("Computers");
        });
        started = true;
    }
    private void seedUser(String username, String password, boolean admin) {
        if (users.findByUsername(username).isPresent()) return;
        var user = Librarian.newLibrarian(username, password, admin ? "Local Administrator" : "Demo Librarian");
        if (admin) user.addAuthority(new Role(Role.ADMIN));
        users.save(user); entities.flush(); journal.changed(user);
    }
}
