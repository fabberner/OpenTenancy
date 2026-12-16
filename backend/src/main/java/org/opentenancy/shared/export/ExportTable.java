package org.opentenancy.shared.export;

import java.util.ArrayList;
import java.util.List;

/**
 * A table to export (requirement 069): a title, lines describing the filters, typed columns and the rows. Values are
 * {@code String}, {@code BigDecimal} or other numbers, {@code LocalDate} or null.
 */
public record ExportTable(String title, List<String> filters, List<Column> columns, List<List<Object>> rows) {

    /** Most rows of one export (requirement 069). */
    public static final int MAX_ROWS = 50_000;

    public ExportTable {
        filters = List.copyOf(filters);
        columns = List.copyOf(columns);
        rows = rows.stream().map(row -> java.util.Collections.unmodifiableList(new ArrayList<>(row))).toList();
    }

    public enum Type {
        TEXT,
        AMOUNT,
        NUMBER,
        PERCENT,
        DATE
    }

    public record Column(String header, Type type) {
    }

    @Override
    public String toString() {
        return "ExportTable[title=" + title + ", rows=" + rows.size() + ", redacted]";
    }

    /** Builds a table column by column and row by row. */
    public static Builder builder(String title) {
        return new Builder(title);
    }

    public static final class Builder {

        private final String title;
        private final List<String> filters = new ArrayList<>();
        private final List<Column> columns = new ArrayList<>();
        private final List<List<Object>> rows = new ArrayList<>();

        private Builder(String title) {
            this.title = title;
        }

        public Builder filter(String line) {
            filters.add(line);
            return this;
        }

        public Builder column(String header, Type type) {
            columns.add(new Column(header, type));
            return this;
        }

        public Builder row(Object... values) {
            rows.add(java.util.Arrays.asList(values));
            return this;
        }

        public ExportTable build() {
            return new ExportTable(title, filters, columns, rows);
        }
    }
}
