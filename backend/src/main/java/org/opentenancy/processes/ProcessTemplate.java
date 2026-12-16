package org.opentenancy.processes;

import java.util.List;
import java.util.Map;

/**
 * A process template (requirement 062): code, object type (LEASE, UNIT, PROPERTY, TICKET, OWNERSHIP_CHANGE), the
 * reference of the deadlines (START, LEASE_START, LEASE_END, TICKET_DATE, DATE, TRANSFER), names per language and the
 * steps. {@code shipped}: from the application; {@code changed}: an own copy of a shipped template.
 */
record ProcessTemplate(String code, String objectType, String reference, Map<String, String> name,
        Map<String, String> description, List<StepDefinition> steps, boolean shipped, boolean changed,
        boolean newerShipped, Integer version) {

    ProcessTemplate {
        name = Map.copyOf(name);
        description = description == null ? Map.of() : Map.copyOf(description);
        steps = List.copyOf(steps);
    }

    String name(String language) {
        return StepDefinition.text(name, language);
    }
}
