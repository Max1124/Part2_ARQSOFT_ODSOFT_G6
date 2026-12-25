package pt.psoft.g1.psoftg1.losssaga;

import java.util.Map;

/**
 * Past-tense domain event of the lost-copy saga, published on {@code LMS.saga}.
 * {@code sagaId} identifies one attempt; the same loan can start a new saga after a rollback.
 */
public record SagaEvent(int schemaVersion, String eventId, String type, String sagaId, String lendingNumber,
                        String isbn, String readerNumber, String reason, String occurredAt) {
    public static final String EXCHANGE = "LMS.saga";
    public static final String LOAN_LOST_REPORTED = "LoanLostReported";
    public static final String COPY_MARKED_LOST = "CopyMarkedLost";
    public static final String COPY_LOSS_FAILED = "CopyLossFailed";
    public static final String READER_BLOCKED = "ReaderBlockedForLostCopy";
    public static final String READER_BLOCK_FAILED = "ReaderBlockFailed";
    public static final String LOAN_LOSS_REVERTED = "LoanLossReverted";

    private static final Map<String, String> ROUTING_KEYS = Map.of(
            LOAN_LOST_REPORTED, "loss.reported.v1",
            COPY_MARKED_LOST, "loss.copy-marked.v1",
            COPY_LOSS_FAILED, "loss.copy-failed.v1",
            READER_BLOCKED, "loss.reader-blocked.v1",
            READER_BLOCK_FAILED, "loss.reader-failed.v1",
            LOAN_LOSS_REVERTED, "loss.reverted.v1");

    public static String routingKey(String type) {
        var key = ROUTING_KEYS.get(type);
        if (key == null) throw new IllegalArgumentException("Unknown saga event type");
        return key;
    }

    public boolean valid() {
        return schemaVersion == 1 && eventId != null && sagaId != null && lendingNumber != null
                && type != null && ROUTING_KEYS.containsKey(type);
    }
}
