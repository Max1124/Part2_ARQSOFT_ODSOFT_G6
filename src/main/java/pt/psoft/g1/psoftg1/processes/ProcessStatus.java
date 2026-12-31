package pt.psoft.g1.psoftg1.processes;

/**
 * RUNNING: the services are doing their steps, one at a time. FINISHING: all did them, only the orchestrator is missing.
 * UNDOING: a step failed or the time ended, so the previous ones are being undone. COMPLETED and UNDONE are final.
 */
public enum ProcessStatus {
    RUNNING, FINISHING, UNDOING, COMPLETED, UNDONE;
    public boolean isFinal() { return this == COMPLETED || this == UNDONE; }
}
