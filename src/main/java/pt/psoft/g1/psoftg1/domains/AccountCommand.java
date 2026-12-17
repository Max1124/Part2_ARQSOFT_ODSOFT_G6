package pt.psoft.g1.psoftg1.domains;

/** Point-to-point credential command. It is never stored in an event or logged. */
public record AccountCommand(int version, String operation, Long userId, String username,
                             String password, String name, String actorToken) {}
