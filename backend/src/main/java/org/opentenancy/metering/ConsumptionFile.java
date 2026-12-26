package org.opentenancy.metering;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.metering.MeteringRepository.FileProfile;
import org.opentenancy.shared.importing.ImportTable;
import org.opentenancy.shared.text.Decimals;

/**
 * A consumption file of a metering company without the web service (requirement 183, decision 522): one row per
 * residential unit, month and service; the columns are named by a profile saved per company.
 */
final class ConsumptionFile {

    /** A usable row. */
    record Row(String billingUnit, String residentialUnit, YearMonth period, MeteredService service,
            BigDecimal amount, UnitOfMeasure unitOfMeasure, BigDecimal benchmark) {
    }

    /** A row that was skipped: its number (1 = first data row) and why. */
    record Problem(int row, String code) {
    }

    record Parsed(List<Row> rows, List<Problem> problems) {
    }

    private static final Pattern MONTH_YEAR = Pattern.compile("^(\\d{1,2})[./-](\\d{4})$");
    private static final Pattern YEAR_MONTH = Pattern.compile("^(\\d{4})[./-](\\d{1,2})$");
    private static final Map<String, MeteredService> SERVICES = Map.ofEntries(
            Map.entry("heating", MeteredService.HEATING), Map.entry("heizung", MeteredService.HEATING),
            Map.entry("wärme", MeteredService.HEATING), Map.entry("waerme", MeteredService.HEATING),
            Map.entry("heat", MeteredService.HEATING),
            Map.entry("hot_water", MeteredService.HOT_WATER), Map.entry("hot water", MeteredService.HOT_WATER),
            Map.entry("warmwasser", MeteredService.HOT_WATER), Map.entry("ww", MeteredService.HOT_WATER),
            Map.entry("cold_water", MeteredService.COLD_WATER), Map.entry("cold water", MeteredService.COLD_WATER),
            Map.entry("kaltwasser", MeteredService.COLD_WATER), Map.entry("kw", MeteredService.COLD_WATER),
            Map.entry("cooling", MeteredService.COOLING), Map.entry("kälte", MeteredService.COOLING),
            Map.entry("kuehlung", MeteredService.COOLING), Map.entry("kühlung", MeteredService.COOLING));
    private static final Map<String, UnitOfMeasure> UNITS = Map.ofEntries(
            Map.entry("kwh", UnitOfMeasure.KWH), Map.entry("m3", UnitOfMeasure.M3), Map.entry("m³", UnitOfMeasure.M3),
            Map.entry("cbm", UnitOfMeasure.M3), Map.entry("hcu", UnitOfMeasure.HCU),
            Map.entry("einheiten", UnitOfMeasure.HCU), Map.entry("einh.", UnitOfMeasure.HCU),
            Map.entry("units", UnitOfMeasure.HCU), Map.entry("striche", UnitOfMeasure.HCU));

    private ConsumptionFile() {
    }

    static Parsed parse(ImportTable table, FileProfile profile) {
        int billing = column(table, profile.billingUnit());
        int residential = column(table, profile.residentialUnit());
        int month = column(table, profile.month());
        int service = column(table, profile.service());
        int amount = column(table, profile.amount());
        int unit = column(table, profile.unit());
        int benchmark = profile.benchmark() == null || profile.benchmark().isBlank() ? -1
                : column(table, profile.benchmark());
        List<Row> rows = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        for (int i = 0; i < table.rows().size(); i++) {
            List<String> row = table.rows().get(i);
            int number = i + 1;
            String billingUnit = limit(cell(row, billing), 20);
            String residentialUnit = limit(cell(row, residential), 20);
            if (billingUnit == null || residentialUnit == null) {
                problems.add(new Problem(number, "UNIT_MISSING"));
                continue;
            }
            YearMonth period = month(cell(row, month));
            if (period == null) {
                problems.add(new Problem(number, "MONTH"));
                continue;
            }
            MeteredService s = lookup(SERVICES, cell(row, service));
            if (s == null) {
                problems.add(new Problem(number, "SERVICE"));
                continue;
            }
            UnitOfMeasure u = lookup(UNITS, cell(row, unit));
            if (u == null) {
                problems.add(new Problem(number, "UNIT_OF_MEASURE"));
                continue;
            }
            BigDecimal value = decimal(cell(row, amount));
            if (value == null || value.signum() < 0) {
                problems.add(new Problem(number, "AMOUNT"));
                continue;
            }
            rows.add(new Row(billingUnit, residentialUnit, period, s, value, u,
                    benchmark < 0 ? null : decimal(cell(row, benchmark))));
        }
        return new Parsed(List.copyOf(rows), List.copyOf(problems));
    }

    /** The index of the named column; an unknown name is a field error of the profile. */
    private static int column(ImportTable table, String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("column");
        }
        for (int i = 0; i < table.headers().size(); i++) {
            if (table.headers().get(i).strip().equalsIgnoreCase(name.strip())) {
                return i;
            }
        }
        throw new IllegalArgumentException(name);
    }

    static YearMonth month(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        try {
            Matcher m = YEAR_MONTH.matcher(text);
            if (m.matches()) {
                return YearMonth.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            }
            m = MONTH_YEAR.matcher(text);
            if (m.matches()) {
                return YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            }
            if (text.matches("^\\d{2}\\.\\d{2}\\.\\d{4}$")) {
                return YearMonth.of(Integer.parseInt(text.substring(6)), Integer.parseInt(text.substring(3, 5)));
            }
            return YearMonth.from(LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text));
        } catch (DateTimeException | NumberFormatException _) {
            return null;
        }
    }

    /**
     * "1.234,5", "1234.5" and "1,234.5" are read; dots grouping thousands only ("1.100", as German files write
     * them) are thousands separators. An empty cell is null.
     */
    static BigDecimal decimal(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip().replace(" ", "");
        if (text.contains(",") && text.contains(".")) {
            text = text.lastIndexOf(',') > text.lastIndexOf('.') ? text.replace(".", "").replace(',', '.')
                    : text.replace(",", "");
        } else if (text.matches("^\\d{1,3}(\\.\\d{3})+$")) {
            text = text.replace(".", "");
        } else {
            text = text.replace(',', '.');
        }
        try {
            return Decimals.parse(text);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static <T> T lookup(Map<String, T> values, String text) {
        return text == null ? null : values.get(text.strip().toLowerCase(Locale.ROOT));
    }

    private static String cell(List<String> row, int index) {
        if (index < 0 || index >= row.size()) {
            return null;
        }
        String value = row.get(index);
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String limit(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
