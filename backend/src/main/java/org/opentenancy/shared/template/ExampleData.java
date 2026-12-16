package org.opentenancy.shared.template;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fictitious data from the variable declarations, for the check render and the preview (ADR-027). */
public final class ExampleData {

    /** A 1 × 1 transparent PNG, standing in for library images. */
    public static final String EXAMPLE_IMAGE = "data:image/png;base64,"
            + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    private ExampleData() {
    }

    public static Map<String, Object> of(List<TemplateVariable> variables) {
        Map<String, Object> data = new LinkedHashMap<>();
        variables.forEach(v -> data.put(v.name(), value(v)));
        return data;
    }

    private static Object value(TemplateVariable variable) {
        return switch (variable.kind()) {
            case TEXT -> variable.example() == null ? variable.name() : variable.example();
            case FLAG -> Boolean.TRUE;
            case IMAGE -> EXAMPLE_IMAGE;
            case MAP -> of(variable.fields());
            case LIST -> variable.fields().isEmpty()
                    ? List.of(example(variable), example(variable))
                    : List.of(of(variable.fields()), of(variable.fields()));
        };
    }

    private static String example(TemplateVariable variable) {
        return variable.example() == null ? variable.name() : variable.example();
    }
}
