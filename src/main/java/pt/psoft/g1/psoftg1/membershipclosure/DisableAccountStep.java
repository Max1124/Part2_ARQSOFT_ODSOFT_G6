package pt.psoft.g1.psoftg1.membershipclosure;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.domains.*;
import pt.psoft.g1.psoftg1.processes.ProcessStep;
import pt.psoft.g1.psoftg1.usermanagement.model.*;

/** Step of UsersC: disables the account of the reader, so there are no more logins. The change is published as an event. */
@Service @Profile("users & domains") @CommandSide
public class DisableAccountStep implements ProcessStep {
    public static final String COMMAND = "DisableAccount";
    private final EntityManager entities;
    private final DisabledAccountRepository disabled;
    private final DomainJournal journal;
    public DisableAccountStep(EntityManager entities, DisabledAccountRepository disabled, DomainJournal journal) {
        this.entities = entities; this.disabled = disabled; this.journal = journal;
    }

    @Override public String command() { return COMMAND; }

    @Override public int apply(String processId, JsonNode data) {
        User user = entities.find(User.class, data.path("userId").asLong());
        if (!(user instanceof Reader)) throw new Refused("The account of the reader does not exist");
        if (!user.isEnabled()) return 0;
        change(user, false);
        disabled.save(new DisabledAccount(processId, user.getId()));
        return 1;
    }

    /** An account that was already disabled before the process stays disabled. */
    @Override public void undo(String processId, JsonNode data) {
        disabled.findById(processId).ifPresent(record -> {
            change(entities.find(User.class, record.getUserId()), true);
            disabled.delete(record);
        });
    }

    private void change(User user, boolean enabled) {
        user.setEnabled(enabled);
        entities.flush();
        journal.changed(user);
    }
}
