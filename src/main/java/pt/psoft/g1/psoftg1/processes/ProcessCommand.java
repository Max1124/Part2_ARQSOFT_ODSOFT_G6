package pt.psoft.g1.psoftg1.processes;

import com.fasterxml.jackson.databind.JsonNode;

/** Order from the orchestrator to one service: do your step, or undo it. {@code replyTo} is the service of the orchestrator. */
public record ProcessCommand(int schemaVersion, String processId, String command, boolean undo, String replyTo, JsonNode data) {
    public boolean valid() {
        return schemaVersion == 1 && processId != null && command != null && replyTo != null && data != null && data.isObject();
    }
}
