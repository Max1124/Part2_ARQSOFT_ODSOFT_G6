package pt.psoft.g1.psoftg1.domains;

import java.lang.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Exists only in the Command instance (C) of a service: changes, publishers of own events, command receivers,
 * sagas, login and scheduled work. The monolith has no role, so there it always exists.
 */
@Target({ElementType.TYPE, ElementType.METHOD}) @Retention(RetentionPolicy.RUNTIME) @Documented
@ConditionalOnProperty(name = "domain.role", havingValue = "command", matchIfMissing = true)
public @interface CommandSide {}
