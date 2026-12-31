package pt.psoft.g1.psoftg1.processes;

import java.util.List;

/** What a process does. The orchestrator (ProcessEngine) knows how to run any of them. */
public interface ProcessDefinition {
    record Step(String service, String command) {}

    String type();

    /** In this order. The step that can refuse comes first, so there is less to undo. */
    List<Step> steps();

    /** Last change, in the service of the orchestrator, after all steps. False when it is not possible yet: it is tried again. */
    boolean finish(ProcessInstance process);
}
