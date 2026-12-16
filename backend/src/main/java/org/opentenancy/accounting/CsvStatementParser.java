package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads bank statements exported as CSV with a mapping per bank account (requirement 008). The first line is the
 * header; columns are found by their (case-insensitive) header names. Quoted fields may contain the separator, line
 * breaks and doubled quotes.
 */
final class CsvStatementParser {

    private CsvStatementParser() {
    }

    static List<StatementTransaction> parse(byte[] content, CsvMapping mapping) {
        String text = withoutBom(new String(content, Charset.forName(mapping.encoding())));
        List<List<String>> rows = rows(text, mapping.delimiter().charAt(0));
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<String, Integer> header = header(rows.getFirst());
        int bookingDate = column(header, mapping.bookingDateColumn(), true);
        int amount = column(header, mapping.amountColumn(), true);
        int valueDate = column(header, mapping.valueDateColumn(), false);
        int name = column(header, mapping.counterpartyNameColumn(), false);
        int iban = column(header, mapping.counterpartyIbanColumn(), false);
        int purpose = column(header, mapping.purposeColumn(), false);
        int reference = column(header, mapping.referenceColumn(), false);
        DateTimeFormatter dates = DateTimeFormatter.ofPattern(mapping.dateFormat());

        List<StatementTransaction> transactions = new ArrayList<>();
        for (List<String> row : rows.subList(1, rows.size())) {
            if (row.stream().allMatch(String::isBlank)) {
                continue;
            }
            BigDecimal value = amount(cell(row, amount), mapping.decimalSeparator());
            if (value.signum() == 0) {
                continue;
            }
            LocalDate valueDay = valueDate < 0 || cell(row, valueDate).isBlank() ? null
                    : date(cell(row, valueDate), dates);
            transactions.add(new StatementTransaction(date(cell(row, bookingDate), dates), valueDay, value.abs(),
                    value.signum() > 0 ? PaymentDirection.IN : PaymentDirection.OUT, blankToNull(cell(row, name)),
                    blankToNull(cell(row, iban).replace(" ", "")), blankToNull(cell(row, purpose)),
                    blankToNull(cell(row, reference))));
        }
        return transactions;
    }

    /** The first rows of a file as they would be imported, with errors per row instead of failing (requirement 214). */
    record CsvPreview(List<String> columns, List<String> missingColumns, List<PreviewRow> rows, String error) {

        static CsvPreview failed(String error) {
            return new CsvPreview(List.of(), List.of(), List.of(), error);
        }
    }

    /**
     * One data row; {@code line} counts the records of the file with the header as 1. {@code error} is
     * {@code InvalidDate} or {@code InvalidAmount}; the fields read before stay filled.
     */
    record PreviewRow(int line, LocalDate bookingDate, LocalDate valueDate, BigDecimal amount,
            PaymentDirection direction, String counterpartyName, String counterpartyIban, String purpose,
            String reference, String error) {

        @Override
        public String toString() {
            return "PreviewRow[line=" + line + ", error=" + error + ", redacted]";
        }
    }

    /**
     * Reads the file with the mapping like {@link #parse} but stops after {@code limit} transactions and collects
     * errors per row: columns of the mapping not in the header, invalid dates and amounts. A file that is not valid
     * in the encoding of the mapping fails with {@code Encoding}, a file without lines with {@code Empty}.
     */
    static CsvPreview preview(byte[] content, CsvMapping mapping, int limit) {
        String text;
        try {
            text = withoutBom(Charset.forName(mapping.encoding()).newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content)).toString());
        } catch (CharacterCodingException _) {
            return CsvPreview.failed("Encoding");
        }
        List<List<String>> rows = rows(text, mapping.delimiter().charAt(0));
        if (rows.isEmpty()) {
            return CsvPreview.failed("Empty");
        }
        List<String> columns = rows.getFirst().stream().map(String::strip).toList();
        Map<String, Integer> header = header(rows.getFirst());
        List<String> missing = new ArrayList<>();
        int bookingDate = find(header, mapping.bookingDateColumn(), missing);
        int amount = find(header, mapping.amountColumn(), missing);
        int valueDate = find(header, mapping.valueDateColumn(), missing);
        int name = find(header, mapping.counterpartyNameColumn(), missing);
        int iban = find(header, mapping.counterpartyIbanColumn(), missing);
        int purpose = find(header, mapping.purposeColumn(), missing);
        int reference = find(header, mapping.referenceColumn(), missing);
        if (bookingDate < 0 || amount < 0) {
            return new CsvPreview(columns, missing, List.of(), null);
        }
        DateTimeFormatter dates = DateTimeFormatter.ofPattern(mapping.dateFormat());
        List<PreviewRow> preview = new ArrayList<>();
        for (int r = 1; r < rows.size() && preview.size() < limit; r++) {
            List<String> row = rows.get(r);
            if (row.stream().allMatch(String::isBlank)) {
                continue;
            }
            String error = null;
            BigDecimal value = null;
            try {
                value = amount(cell(row, amount), mapping.decimalSeparator());
            } catch (IllegalArgumentException _) {
                error = "InvalidAmount";
            }
            if (value != null && value.signum() == 0) {
                continue;
            }
            LocalDate booking = null;
            LocalDate valueDay = null;
            try {
                booking = date(cell(row, bookingDate), dates);
                valueDay = valueDate < 0 || cell(row, valueDate).isBlank() ? null : date(cell(row, valueDate), dates);
            } catch (IllegalArgumentException _) {
                error = error == null ? "InvalidDate" : error;
            }
            preview.add(new PreviewRow(r + 1, booking, valueDay, value == null ? null : value.abs(),
                    value == null ? null : value.signum() > 0 ? PaymentDirection.IN : PaymentDirection.OUT,
                    blankToNull(cell(row, name)), blankToNull(cell(row, iban).replace(" ", "")),
                    blankToNull(cell(row, purpose)), blankToNull(cell(row, reference)), error));
        }
        return new CsvPreview(columns, missing, preview, null);
    }

    private static String withoutBom(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static Map<String, Integer> header(List<String> names) {
        Map<String, Integer> header = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            header.put(names.get(i).strip().toLowerCase(Locale.ROOT), i);
        }
        return header;
    }

    /** The index of a mapped column, -1 if not mapped or not found; names not found are added to {@code missing}. */
    private static int find(Map<String, Integer> header, String name, List<String> missing) {
        if (name == null || name.isBlank()) {
            return -1;
        }
        Integer index = header.get(name.strip().toLowerCase(Locale.ROOT));
        if (index == null) {
            missing.add(name.strip());
            return -1;
        }
        return index;
    }

    /** "1.234,56" or "-1,234.56" depending on the decimal separator; currency signs and spaces are ignored. */
    static BigDecimal amount(String text, String decimalSeparator) {
        String cleaned = text.replaceAll("[^0-9,.+-]", "");
        String grouping = ",".equals(decimalSeparator) ? "." : ",";
        cleaned = cleaned.replace(grouping, "").replace(decimalSeparator, ".");
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid amount in CSV file", e);
        }
    }

    private static LocalDate date(String text, DateTimeFormatter format) {
        try {
            return LocalDate.parse(text.strip(), format);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid date in CSV file", e);
        }
    }

    private static int column(Map<String, Integer> header, String name, boolean required) {
        if (name == null || name.isBlank()) {
            if (required) {
                throw new IllegalArgumentException("CSV mapping without required column");
            }
            return -1;
        }
        Integer index = header.get(name.strip().toLowerCase(Locale.ROOT));
        if (index == null && required) {
            throw new IllegalArgumentException("CSV column not found");
        }
        return index == null ? -1 : index;
    }

    private static String cell(List<String> row, int index) {
        return index < 0 || index >= row.size() ? "" : row.get(index).strip();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** RFC 4180 style splitting into rows and fields; empty lines are skipped. */
    static List<List<String>> rows(String text, char delimiter) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == delimiter) {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString());
                field.setLength(0);
                if (!(row.size() == 1 && row.getFirst().isEmpty())) {
                    rows.add(row);
                }
                row = new ArrayList<>();
            } else {
                field.append(c);
            }
            i++;
        }
        if (!field.isEmpty() || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }
}
