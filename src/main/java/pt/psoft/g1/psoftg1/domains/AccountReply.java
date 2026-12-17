package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.JsonNode;

public record AccountReply(int status, String error, JsonNode account) {}
