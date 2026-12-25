package pt.psoft.g1.psoftg1.losssaga;

/** A service-side handler of saga events. Handlers must be idempotent: delivery is at least once. */
public interface SagaParticipant {
    boolean handles(String type);
    void on(SagaEvent event);
}
