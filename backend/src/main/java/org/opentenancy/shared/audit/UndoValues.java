package org.opentenancy.shared.audit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The old values of an audit entry for {@link UndoTarget}: each getter returns the old value when the column was
 * changed, otherwise the current value passed in, so a target builds its normal update from the current record.
 * Values are JSON values of the audit log: text, number, boolean or null.
 */
public final class UndoValues {

    private final Map<String, Object> values;

    public UndoValues(Map<String, Object> values) {
        this.values = new HashMap<>(values);
    }

    private boolean changed(String column) {
        return values.containsKey(column);
    }

    public String text(String column, String current) {
        if (!changed(column)) {
            return current;
        }
        Object value = values.get(column);
        return value == null ? null : value.toString();
    }

    public BigDecimal decimal(String column, BigDecimal current) {
        String value = text(column, current == null ? null : current.toPlainString());
        return value == null ? null : new BigDecimal(value);
    }

    public Integer integer(String column, Integer current) {
        BigDecimal value = decimal(column, current == null ? null : BigDecimal.valueOf(current));
        return value == null ? null : value.intValueExact();
    }

    public Long id(String column, Long current) {
        BigDecimal value = decimal(column, current == null ? null : BigDecimal.valueOf(current));
        return value == null ? null : value.longValueExact();
    }

    /** A text array column (JSON array in the audit log); null becomes an empty list. */
    public List<String> textList(String column, List<String> current) {
        if (!changed(column)) {
            return current;
        }
        Object value = values.get(column);
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return value == null ? List.of() : List.of(value.toString());
    }

    public boolean bool(String column, boolean current) {
        return changed(column) ? Boolean.TRUE.equals(values.get(column)) : current;
    }

    public LocalDate date(String column, LocalDate current) {
        String value = text(column, current == null ? null : current.toString());
        return value == null ? null : LocalDate.parse(value);
    }

    public <E extends Enum<E>> E enumValue(String column, Class<E> type, E current) {
        String value = text(column, current == null ? null : current.name());
        return value == null ? null : Enum.valueOf(type, value);
    }

    @Override
    public String toString() {
        return "UndoValues[columns=" + values.size() + ", redacted]";
    }
}
