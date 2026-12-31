package pt.psoft.g1.psoftg1.processes;

/** Answer of a service. {@code done} is false when the service refuses the step, and {@code reason} says why. */
public record ProcessReply(int schemaVersion, String processId, String command, boolean undo, boolean done, int changed, String reason) {}
