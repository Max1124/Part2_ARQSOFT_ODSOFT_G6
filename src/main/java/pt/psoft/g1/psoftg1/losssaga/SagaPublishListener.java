package pt.psoft.g1.psoftg1.losssaga;

/** Told when the relayer gives up publishing the event that starts a saga, so the owner can roll it back. */
public interface SagaPublishListener {
    void onAbandoned(SagaEvent event);
}
