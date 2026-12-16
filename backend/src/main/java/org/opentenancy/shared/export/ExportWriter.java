package org.opentenancy.shared.export;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

/**
 * Writes an {@link ExportTable} (requirement 069).
 *
 * <ul>
 *   <li>Excel: title row, filter rows, bold header row frozen with autofilter; amounts as numbers with the euro
 *       format, dates as dates, text never evaluated as a formula.</li>
 *   <li>CSV: UTF-8 with byte order mark, semicolon, numbers and dates in the notation of the language (German:
 *       decimal comma), only the header and the data rows; cells starting like a formula are neutralized.</li>
 * </ul>
 */
public final class ExportWriter {

    private ExportWriter() {
    }

    public static byte[] write(ExportTable table, ExportFormat format, Locale locale) {
        return format == ExportFormat.XLSX ? excel(table) : csv(table, locale);
    }

    static byte[] csv(ExportTable table, Locale locale) {
        boolean german = "de".equals(locale.getLanguage());
        DecimalFormat amount = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(german ? Locale.GERMANY
                : Locale.UK));
        DecimalFormat number = new DecimalFormat("0.##########", DecimalFormatSymbols.getInstance(german
                ? Locale.GERMANY : Locale.UK));
        DateTimeFormatter date = DateTimeFormatter.ofPattern(german ? "dd.MM.yyyy" : "dd/MM/yyyy");
        try (var out = new ByteArrayOutputStream()) {
            out.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            try (var printer = new CSVPrinter(new OutputStreamWriter(out, StandardCharsets.UTF_8),
                    CSVFormat.DEFAULT.builder().setDelimiter(';').build())) {
                printer.printRecord(table.columns().stream().map(ExportTable.Column::header).toList());
                for (List<Object> row : table.rows()) {
                    printer.printRecord(java.util.stream.IntStream.range(0, table.columns().size()).mapToObj(i -> {
                        Object value = i < row.size() ? row.get(i) : null;
                        if (value == null) {
                            return "";
                        }
                        return switch (table.columns().get(i).type()) {
                            case AMOUNT -> amount.format(value);
                            case NUMBER, PERCENT -> number.format(value);
                            case DATE -> value instanceof LocalDate d ? date.format(d) : neutralize(value.toString());
                            case TEXT -> neutralize(value.toString());
                        };
                    }).toList());
                }
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] excel(ExportTable table) {
        try (var out = new ByteArrayOutputStream()) {
            Workbook workbook = new Workbook(out, "OpenTenancy", "1.0");
            Worksheet sheet = workbook.newWorksheet(sheetName(table.title()));
            int r = 0;
            sheet.value(r, 0, table.title());
            sheet.style(r, 0).bold().fontSize(14).set();
            r++;
            for (String filter : table.filters()) {
                sheet.value(r++, 0, filter);
            }
            r++;
            int header = r;
            for (int c = 0; c < table.columns().size(); c++) {
                sheet.value(header, c, table.columns().get(c).header());
                sheet.style(header, c).bold().fillColor("DDE6EE").set();
            }
            for (List<Object> row : table.rows()) {
                r++;
                for (int c = 0; c < table.columns().size() && c < row.size(); c++) {
                    Object value = row.get(c);
                    if (value == null) {
                        continue;
                    }
                    switch (table.columns().get(c).type()) {
                        case AMOUNT -> {
                            sheet.value(r, c, (Number) value);
                            sheet.style(r, c).format("#,##0.00 \"€\"").set();
                        }
                        case NUMBER -> sheet.value(r, c, (Number) value);
                        case PERCENT -> {
                            sheet.value(r, c, ((BigDecimal) toDecimal(value)).movePointLeft(2));
                            sheet.style(r, c).format("0.0 %").set();
                        }
                        case DATE -> {
                            if (value instanceof LocalDate d) {
                                sheet.value(r, c, d);
                                sheet.style(r, c).format("dd.mm.yyyy").set();
                            } else {
                                sheet.value(r, c, value.toString());
                            }
                        }
                        case TEXT -> sheet.value(r, c, value.toString());
                    }
                }
            }
            if (!table.columns().isEmpty()) {
                sheet.freezePane(0, header + 1);
                sheet.setAutoFilter(header, 0, Math.max(r, header), table.columns().size() - 1);
            }
            workbook.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Object toDecimal(Object value) {
        return value instanceof BigDecimal b ? b : new BigDecimal(value.toString());
    }

    /** Excel sheet names: at most 31 characters, without : \ / ? * [ ]. */
    static String sheetName(String title) {
        String name = title.replaceAll("[:\\\\/?*\\[\\]]", " ").strip();
        return name.isEmpty() ? "Export" : name.length() > 31 ? name.substring(0, 31) : name;
    }

    /** CSV injection (OWASP): cells starting with = + - @ tab or CR get a leading apostrophe. */
    static String neutralize(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r'
                ? "'" + value : value;
    }
}
