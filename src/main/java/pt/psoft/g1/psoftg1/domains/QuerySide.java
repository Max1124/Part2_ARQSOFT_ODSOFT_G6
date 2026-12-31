package pt.psoft.g1.psoftg1.domains;

import java.lang.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/** Exists only in the Query instances (Q) of a service, which answer GET with their own copy of the data. */
@Target({ElementType.TYPE, ElementType.METHOD}) @Retention(RetentionPolicy.RUNTIME) @Documented
@ConditionalOnProperty(name = "domain.role", havingValue = "query")
public @interface QuerySide {}
