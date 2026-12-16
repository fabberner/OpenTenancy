package org.opentenancy.shared.request;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.opentenancy.shared.api.FieldValidationException;
import tools.jackson.databind.JsonNode;

/** Reading the JSON data of a request with the validation codes of the forms (requirement 059). */
public final class Payloads {

    private Payloads() {
    }

    /** A text, stripped; null if absent and not required. */
    public static String text(JsonNode payload, String name, int max, boolean required) {
        JsonNode node = payload == null ? null : payload.get(name);
        String value = node == null || node.isNull() ? null : node.asString().strip();
        if (value == null || value.isEmpty()) {
            if (required) {
                throw new FieldValidationException("payload." + name, "NotBlank");
            }
            return null;
        }
        if (value.length() > max) {
            throw new FieldValidationException("payload." + name, "Size");
        }
        return value;
    }

    public static LocalDate date(JsonNode payload, String name, boolean required) {
        String value = text(payload, name, 10, required);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException _) {
            throw new FieldValidationException("payload." + name, "Date");
        }
    }

    /** One of the allowed values. */
    public static String choice(JsonNode payload, String name, List<String> allowed, boolean required) {
        String value = text(payload, name, 50, required);
        if (value != null && !allowed.contains(value)) {
            throw new FieldValidationException("payload." + name, "Choice");
        }
        return value;
    }

    public static boolean flag(JsonNode payload, String name) {
        JsonNode node = payload == null ? null : payload.get(name);
        return node != null && node.asBoolean();
    }

    public static Long id(JsonNode payload, String name, boolean required) {
        JsonNode node = payload == null ? null : payload.get(name);
        if (node == null || node.isNull() || !node.canConvertToLong()) {
            if (required) {
                throw new FieldValidationException("payload." + name, "NotNull");
            }
            return null;
        }
        return node.asLong();
    }
}
