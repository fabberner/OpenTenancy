package org.opentenancy.shared.importing;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.text.Decimals;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;

/**
 * A table as read from or written to a CSV or Excel file (requirements 045 and 096): the column titles of the first
 * row and the values of the other rows, all as text. Nothing is stored or logged; no domain logic.
 */
public record ImportTable(List<String> headers, List<List<String>> rows) {

    /** At most this many data rows per import (decision 134). */
    public static final int MAX_ROWS = 5000;

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final String FILE = "file";

    public ImportTable {
        headers = List.copyOf(headers);
        rows = rows.stream().map(row -> row.stream().map(v -> v == null ? "" : v).toList()).toList();
    }

    /** Excel files start like every ZIP file; everything else is read as CSV. */
    public static ImportTable read(byte[] content) {
        if (content.length >= 2 && content[0] == 'P' && content[1] == 'K') {
            return readExcel(content);
        }
        return readCsv(decode(content));
    }

    /** UTF-8 (with or without byte order mark), otherwise Windows-1252 as written by older Excel versions. */
    public static String decode(byte[] content) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(content)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException _) {
            return new String(content, WINDOWS_1252);
        }
    }

    /** CSV with ";" or "," – whichever the first line contains more often. */
    public static ImportTable readCsv(String text) {
        String firstLine = text.lines().findFirst().orElse("");
        char delimiter = count(firstLine, ';') > 0 && count(firstLine, ';') >= count(firstLine, ',') ? ';' : ',';
        CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setIgnoreEmptyLines(true)
                .setTrim(true).build();
        List<List<String>> lines = new ArrayList<>();
        try (var parser = format.parse(new StringReader(text))) {
            for (CSVRecord line : parser) {
                lines.add(line.toList());
                if (lines.size() > MAX_ROWS + 1) {
                    throw tooManyRows();
                }
            }
        } catch (IOException | UncheckedIOException | IllegalStateException _) {
            throw new FieldValidationException(FILE, "UnreadableFile");
        }
        return of(lines);
    }

    public static ImportTable readExcel(byte[] content) {
        List<List<String>> lines = new ArrayList<>();
        checkExcel(content);
        try (InputStream in = new ByteArrayInputStream(content);
                ReadableWorkbook workbook = new ReadableWorkbook(in);
                var stream = workbook.getFirstSheet().openStream()) {
            Iterator<Row> rows = stream.iterator();
            while (rows.hasNext()) {
                Row row = rows.next();
                List<String> values = new ArrayList<>();
                for (int i = 0; i < row.getCellCount(); i++) {
                    values.add(text(row.getCell(i)));
                }
                if (values.stream().anyMatch(v -> !v.isEmpty())) {
                    lines.add(values);
                }
                if (lines.size() > MAX_ROWS + 1) {
                    throw tooManyRows();
                }
            }
        } catch (IOException | UncheckedIOException | IllegalStateException _) {
            throw new FieldValidationException(FILE, "UnreadableFile");
        }
        return of(lines);
    }

    private static void checkExcel(byte[] content) {
        try {
            ExcelLimits.check(content);
        } catch (IOException | IllegalArgumentException _) {
            throw new FieldValidationException(FILE, "UnreadableFile");
        }
    }

    /** Cell text; whole numbers without decimals, so that postal codes and dates (as serial numbers) survive. */
    private static String text(Cell cell) {
        if (cell == null || cell.getType() == CellType.EMPTY) {
            return "";
        }
        if (cell.getType() == CellType.NUMBER) {
            BigDecimal number = cell.asNumber().stripTrailingZeros();
            if (!Decimals.inRange(number)) {
                return number.toString();
            }
            return number.scale() <= 0 ? number.toBigInteger().toString() : number.toPlainString();
        }
        return cell.getText() == null ? "" : cell.getText().strip();
    }

    private static ImportTable of(List<List<String>> lines) {
        if (lines.size() < 2) {
            throw new FieldValidationException(FILE, "EmptyFile");
        }
        return new ImportTable(lines.getFirst(), lines.subList(1, lines.size()));
    }

    private static FieldValidationException tooManyRows() {
        return new FieldValidationException(FILE, "TooManyRows");
    }

    private static long count(String text, char c) {
        return text.chars().filter(ch -> ch == c).count();
    }

    /** CSV with ";" (as Excel expects in Germany), UTF-8 with byte order mark; formula-like cells are neutralized. */
    public byte[] toCsv() {
        try (var out = new ByteArrayOutputStream()) {
            out.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            try (var printer = new CSVPrinter(new OutputStreamWriter(out, StandardCharsets.UTF_8),
                    CSVFormat.DEFAULT.builder().setDelimiter(';').build())) {
                printer.printRecord(headers);
                for (List<String> row : rows) {
                    printer.printRecord(row.stream().map(ImportTable::neutralize).toList());
                }
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Excel workbook with one sheet; all cells are text, so nothing is evaluated as a formula. */
    public byte[] toExcel(String sheetName) {
        try (var out = new ByteArrayOutputStream()) {
            Workbook workbook = new Workbook(out, "OpenTenancy", "1.0");
            Worksheet sheet = workbook.newWorksheet(sheetName);
            for (int c = 0; c < headers.size(); c++) {
                sheet.value(0, c, headers.get(c));
                sheet.style(0, c).bold().set();
            }
            for (int r = 0; r < rows.size(); r++) {
                List<String> row = rows.get(r);
                for (int c = 0; c < row.size(); c++) {
                    if (!row.get(c).isEmpty()) {
                        sheet.value(r + 1, c, row.get(c));
                    }
                }
            }
            workbook.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** An Excel workbook with one sheet per table, in the order of the map (requirement 156). */
    public static byte[] toExcel(java.util.SequencedMap<String, ImportTable> sheets) {
        try (var out = new ByteArrayOutputStream()) {
            Workbook workbook = new Workbook(out, "OpenTenancy", "1.0");
            sheets.forEach((name, table) -> write(workbook.newWorksheet(name), table.headers(), table.rows()));
            workbook.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every sheet of an Excel workbook by its name (empty sheets have no headers); at most MAX_ROWS rows each. */
    public static java.util.Map<String, ImportTable> readSheets(byte[] content) {
        java.util.Map<String, ImportTable> sheets = new java.util.LinkedHashMap<>();
        checkExcel(content);
        try (InputStream in = new ByteArrayInputStream(content); ReadableWorkbook workbook = new ReadableWorkbook(in)) {
            for (var sheet : workbook.getSheets().toList()) {
                List<List<String>> lines = new ArrayList<>();
                try (var stream = sheet.openStream()) {
                    Iterator<Row> rows = stream.iterator();
                    while (rows.hasNext()) {
                        Row row = rows.next();
                        List<String> values = new ArrayList<>();
                        for (int i = 0; i < row.getCellCount(); i++) {
                            values.add(text(row.getCell(i)));
                        }
                        if (values.stream().anyMatch(v -> !v.isEmpty())) {
                            lines.add(values);
                        }
                        if (lines.size() > MAX_ROWS + 1) {
                            throw tooManyRows();
                        }
                    }
                }
                sheets.put(sheet.getName(), lines.isEmpty() ? new ImportTable(List.of(), List.of())
                        : new ImportTable(lines.getFirst(), lines.subList(1, lines.size())));
            }
        } catch (IOException | UncheckedIOException | IllegalStateException _) {
            throw new FieldValidationException(FILE, "UnreadableFile");
        }
        return sheets;
    }

    /** Excel workbook with this table as first sheet and a second sheet of plain rows, e.g. explanations. */
    public byte[] toExcel(String sheetName, String secondSheetName, List<List<String>> secondSheet) {
        try (var out = new ByteArrayOutputStream()) {
            Workbook workbook = new Workbook(out, "OpenTenancy", "1.0");
            write(workbook.newWorksheet(sheetName), headers, rows);
            write(workbook.newWorksheet(secondSheetName), secondSheet.getFirst(),
                    secondSheet.subList(1, secondSheet.size()));
            workbook.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Worksheet sheet, List<String> header, List<List<String>> lines) {
        for (int c = 0; c < header.size(); c++) {
            sheet.value(0, c, header.get(c));
            sheet.style(0, c).bold().set();
        }
        for (int r = 0; r < lines.size(); r++) {
            List<String> row = lines.get(r);
            for (int c = 0; c < row.size(); c++) {
                if (row.get(c) != null && !row.get(c).isEmpty()) {
                    sheet.value(r + 1, c, row.get(c));
                }
            }
        }
    }

    /** CSV injection (OWASP): cells starting with = + - @ tab or CR get a leading apostrophe; the import removes it. */
    public static String neutralize(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r'
                ? "'" + value : value;
    }

    /** The value of a cell of an import: trimmed, an apostrophe of {@link #neutralize} removed, null if empty. */
    public static String value(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip();
        if (value.length() > 1 && value.charAt(0) == '\'' && "=+-@".indexOf(value.charAt(1)) >= 0) {
            value = value.substring(1);
        }
        return value.isEmpty() ? null : value;
    }

    public static Locale language(String code) {
        return "de".equals(code) ? Locale.GERMAN : Locale.ENGLISH;
    }

    @Override
    public String toString() {
        return "ImportTable[" + headers.size() + " columns, " + rows.size() + " rows, redacted]";
    }
}
