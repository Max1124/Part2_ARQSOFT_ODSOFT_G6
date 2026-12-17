package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.JsonNode;

/** Versioned public aggregate snapshot. Credentials and file contents never appear in events. */
public record DomainEvent(int schemaVersion, String eventId, String owner, String kind,
                          long aggregateId, long revision, boolean deleted, JsonNode data) {}
