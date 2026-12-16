package org.opentenancy.processes;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A step of a template (requirement 062): texts per language (own templates have one language), the deadline as days
 * from the reference date of the process (or from the start with {@code fromStart}), the assignee rule (RESPONSIBLE,
 * STARTER, NONE or USER with {@code assigneeId}), optional, waits for the previous step, and the linked action.
 * {@code reference} overrides the reference date of the template for this step (e.g. LAND_REGISTER in a change of
 * owner); {@code condition} names when the step applies (e.g. WEG), else it is skipped automatically (requirement 063).
 */
record StepDefinition(Map<String, String> title, Map<String, String> description, int offsetDays, boolean optional,
        boolean waits, boolean fromStart, String assignee, Long assigneeId, Action action,
        @JsonInclude(JsonInclude.Include.NON_NULL) String reference,
        @JsonInclude(JsonInclude.Include.NON_NULL) String condition) {

    StepDefinition(Map<String, String> title, Map<String, String> description, int offsetDays, boolean optional,
            boolean waits, boolean fromStart, String assignee, Long assigneeId, Action action) {
        this(title, description, offsetDays, optional, waits, fromStart, assignee, assigneeId, action, null, null);
    }

    /** A function the step links to, e.g. WRITE_LETTER with the template code; null for none. */
    record Action(String kind, String param) {
    }

    StepDefinition {
        title = Map.copyOf(title);
        description = description == null ? Map.of() : Map.copyOf(description);
        assignee = assignee == null ? "RESPONSIBLE" : assignee;
    }

    String title(String language) {
        return text(title, language);
    }

    String description(String language) {
        return description.isEmpty() ? null : text(description, language);
    }

    static String text(Map<String, String> texts, String language) {
        String value = texts.get(language);
        if (value == null) {
            value = texts.getOrDefault("de", texts.values().stream().findFirst().orElse(""));
        }
        return value;
    }
}
