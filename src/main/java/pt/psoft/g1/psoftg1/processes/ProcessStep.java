package pt.psoft.g1.psoftg1.processes;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The part of a process that belongs to one service. It runs in one transaction, with the lock of the service.
 * Repeated and late commands never arrive here: ProcessCommandsReceiver stops them.
 */
public interface ProcessStep {
    /** Name of the command that starts this step. */
    String command();

    /** Does the step and returns how many items it changed. */
    int apply(String processId, JsonNode data);

    /** Returns only what {@link #apply} changed in the same process. */
    void undo(String processId, JsonNode data);

    /** The rules do not allow the step. The process is undone. */
    class Refused extends RuntimeException {
        public Refused(String reason) { super(reason); }
    }

    /** The service does not have the data yet, for example an event that is still arriving. The command is sent again. */
    class NotReady extends RuntimeException {
        public NotReady(String reason) { super(reason); }
    }
}
