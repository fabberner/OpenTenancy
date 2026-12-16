package org.opentenancy.shared.bulk;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.FieldValidationException;

/**
 * The parameters of a bulk run as entered (e.g. a date, a percentage, a justification); invalid or missing values
 * fail as validation errors of the field {@code parameters.<name>}.
 */
public record BulkParameters(Map<String, String> values) {

    public BulkParameters {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    public Optional<String> text(String name) {
        return Optional.ofNullable(values.get(name)).map(String::strip).filter(v -> !v.isEmpty());
    }

    public String requiredText(String name) {
        return text(name).orElseThrow(() -> invalid(name, "NotBlank"));
    }

    public Optional<LocalDate> date(String name) {
        try {
            return text(name).map(LocalDate::parse);
        } catch (DateTimeParseException _) {
            throw invalid(name, "Date");
        }
    }

    public LocalDate requiredDate(String name) {
        return date(name).orElseThrow(() -> invalid(name, "NotNull"));
    }

    public Optional<BigDecimal> decimal(String name) {
        try {
            return text(name).map(BigDecimal::new);
        } catch (NumberFormatException _) {
            throw invalid(name, "Decimal");
        }
    }

    public <E extends Enum<E>> E enumValue(String name, Class<E> type, E fallback) {
        try {
            return text(name).map(v -> Enum.valueOf(type, v)).orElse(fallback);
        } catch (IllegalArgumentException _) {
            throw invalid(name, "Invalid");
        }
    }

    public static FieldValidationException invalid(String name, String code) {
        return new FieldValidationException("parameters." + name, code);
    }

    @Override
    public String toString() {
        return "BulkParameters" + values.keySet();
    }
}
