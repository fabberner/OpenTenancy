package org.opentenancy.reports;

import static org.opentenancy.shared.export.ExportTable.Type.AMOUNT;
import static org.opentenancy.shared.export.ExportTable.Type.DATE;
import static org.opentenancy.shared.export.ExportTable.Type.NUMBER;
import static org.opentenancy.shared.export.ExportTable.Type.PERCENT;
import static org.opentenancy.shared.export.ExportTable.Type.TEXT;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.reports.Letting.TurnoverYear;
import org.opentenancy.reports.Letting.VacancyMonth;
import org.opentenancy.reports.ReportService.ArrearsLease;
import org.opentenancy.reports.ReportService.CostReport;
import org.opentenancy.reports.ReportService.CostSeries;
import org.opentenancy.reports.ReportService.FinanceMonth;
import org.opentenancy.reports.ReportService.Filter;
import org.opentenancy.reports.ReportService.HeatingYear;
import org.opentenancy.reports.ReportService.ReceivedLease;
import org.opentenancy.reports.ReportService.ReceivedMonth;
import org.opentenancy.reports.ReportService.RentRollRow;
import org.opentenancy.reports.ReportService.UnitCosts;
import org.opentenancy.shared.export.ExportTable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The reports as tables to export (requirement 069): the same data as on the screen, one row per line of the
 * screen's table or per point of the chart.
 */
@Component
class ReportExports {

    /** The kinds of report exports; also the file names. */
    enum Kind {
        VACANCY("vacancy"),
        TURNOVER("turnover"),
        RENT_ROLL("rent-roll"),
        RECEIVED("expected-and-received-rent"),
        ARREARS("arrears"),
        OPERATING_COSTS("operating-costs"),
        COSTS_PER_UNIT("costs-per-unit"),
        HEATING("heating-costs"),
        REPAIRS("repair-costs"),
        FINANCES("income-and-expenses");

        private final String fileName;

        Kind(String fileName) {
            this.fileName = fileName;
        }

        String fileName() {
            return fileName;
        }
    }

    private final ReportService service;
    private final ReportRepository repository;
    private final MessageSource messages;

    ReportExports(ReportService service, ReportRepository repository, MessageSource messages) {
        this.service = service;
        this.repository = repository;
        this.messages = messages;
    }

    ExportTable table(Kind kind, Filter filter, Locale locale) {
        Texts t = new Texts(locale);
        ExportTable.Builder table = ExportTable.builder(t.get("export.report." + kind.name()));
        filters(table, filter, t);
        switch (kind) {
            case VACANCY -> vacancy(table, filter, t);
            case TURNOVER -> turnover(table, filter, t);
            case RENT_ROLL -> rentRoll(table, filter, t);
            case RECEIVED -> received(table, filter, t);
            case ARREARS -> arrears(table, filter, t);
            case OPERATING_COSTS -> operatingCosts(table, filter, t);
            case COSTS_PER_UNIT -> costsPerUnit(table, filter, t);
            case HEATING -> heating(table, filter, t);
            case REPAIRS -> repairs(table, filter, t);
            case FINANCES -> finances(table, filter, t);
        }
        return table.build();
    }

    /** The filters as text lines for the title rows and the audit log. */
    String describe(Filter filter, Locale locale) {
        ExportTable.Builder table = ExportTable.builder("");
        filters(table, filter, new Texts(locale));
        return String.join("; ", table.build().filters());
    }

    private void filters(ExportTable.Builder table, Filter filter, Texts t) {
        if (filter.propertyId() != null) {
            table.filter(t.get("export.filter.property") + ": " + repository.propertyName(filter.propertyId()));
        }
        if (filter.ownerId() != null) {
            table.filter(t.get("export.filter.owner") + ": " + repository.contactName(filter.ownerId()));
        }
        table.filter(t.get("export.filter.period") + ": " + filter.from() + " – " + filter.to());
        table.filter(t.get("export.filter.date") + ": " + service.today());
    }

    private void vacancy(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.month"), TEXT).column(t.get("export.col.vacancyRate"), PERCENT)
                .column(t.get("export.col.vacantArea"), NUMBER).column(t.get("export.col.vacantUnits"), NUMBER)
                .column(t.get("export.col.lostBaseRent"), AMOUNT);
        for (VacancyMonth m : service.vacancy(filter).months()) {
            table.row(m.month().toString(), m.rate(), m.vacantArea(), m.vacantUnits(), m.lostBaseRent());
        }
    }

    private void turnover(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.year"), NUMBER).column(t.get("export.col.units"), NUMBER)
                .column(t.get("export.col.moveOuts"), NUMBER).column(t.get("export.col.turnoverRate"), PERCENT)
                .column(t.get("export.col.vacancyDays"), NUMBER);
        for (TurnoverYear y : service.turnover(filter).years()) {
            table.row(y.year(), y.units(), y.moveOuts(), y.rate(), y.averageVacancyDays());
        }
    }

    private void rentRoll(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.property"), TEXT).column(t.get("export.col.units"), TEXT)
                .column(t.get("export.col.lease"), TEXT).column(t.get("export.col.tenants"), TEXT)
                .column(t.get("export.col.area"), NUMBER).column(t.get("export.col.baseRent"), AMOUNT)
                .column(t.get("export.col.utilityPrepayment"), AMOUNT)
                .column(t.get("export.col.heatingPrepayment"), AMOUNT).column(t.get("export.col.otherRent"), AMOUNT)
                .column(t.get("export.col.totalRent"), AMOUNT).column(t.get("export.col.baseRentPerSqm"), AMOUNT)
                .column(t.get("export.col.lastRentChange"), DATE);
        for (RentRollRow r : service.rentRoll(filter)) {
            table.row(r.propertyName(), String.join(", ", r.unitNames()),
                    r.vacant() ? t.get("export.vacant") : r.reference(), String.join("; ", r.tenantNames()),
                    r.area(), r.baseRent(), r.utilityPrepayment(), r.heatingPrepayment(), r.otherRent(), r.total(),
                    r.baseRentPerSqm(), r.lastRentChange());
        }
    }

    private void received(ExportTable.Builder table, Filter filter, Texts t) {
        ReportService.ReceivedReport report = service.received(filter);
        table.column(t.get("export.col.month"), TEXT).column(t.get("export.col.lease"), TEXT)
                .column(t.get("export.col.tenants"), TEXT).column(t.get("export.col.property"), TEXT)
                .column(t.get("export.col.expected"), AMOUNT).column(t.get("export.col.paid"), AMOUNT)
                .column(t.get("export.col.status"), TEXT);
        for (ReceivedLease lease : report.leases()) {
            lease.months().forEach(c -> {
                if (c.status() != ReportService.CellStatus.NONE) {
                    table.row(c.month().toString(), lease.reference(), String.join("; ", lease.tenantNames()),
                            lease.propertyName(), c.expected(), c.paid(), t.get("export.status." + c.status()));
                }
            });
        }
        for (ReceivedMonth m : report.months()) {
            table.row(m.month().toString(), t.get("export.total"), null, null, m.expected(),
                    m.inTime().add(m.late()), null);
        }
    }

    private void arrears(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.lease"), TEXT).column(t.get("export.col.tenants"), TEXT)
                .column(t.get("export.col.property"), TEXT).column(t.get("export.col.missing"), AMOUNT)
                .column(t.get("export.col.oldestDue"), DATE).column(t.get("export.col.daysOverdue"), NUMBER)
                .column(t.get("export.col.ageBand"), TEXT);
        for (ArrearsLease a : service.arrears(filter).leases()) {
            table.row(a.reference(), String.join("; ", a.tenantNames()), a.propertyName(), a.total(),
                    a.oldestDueDate(), a.daysOverdue(), t.get("export.band." + a.ageBand()));
        }
    }

    private void operatingCosts(ExportTable.Builder table, Filter filter, Texts t) {
        CostReport report = service.operatingCosts(filter);
        yearColumns(table, t.get("export.col.costType"), report.years());
        for (CostSeries s : report.costTypes()) {
            table.row(yearRow(t.german() ? s.name() : s.nameEn(), report.years(), s.years()));
        }
        table.row(yearRow(t.get("export.total"), report.years(), report.totals()));
        table.row(yearRow(t.get("export.col.perSqmMonth"), report.years(), report.perSqmMonth()));
    }

    private void costsPerUnit(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.property"), TEXT).column(t.get("export.col.units"), TEXT)
                .column(t.get("export.col.year"), NUMBER).column(t.get("export.col.costs"), AMOUNT)
                .column(t.get("export.col.area"), NUMBER).column(t.get("export.col.perSqmMonth"), AMOUNT)
                .column(t.get("export.col.aboveAverage"), TEXT);
        for (UnitCosts u : service.costsPerUnit(filter).units()) {
            table.row(u.propertyName(), u.unitName(), u.year(), u.costs(), u.area(), u.perSqmMonth(),
                    u.aboveAverage() ? t.get("export.yes") : "");
        }
    }

    private void heating(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.year"), NUMBER).column(t.get("export.col.costs"), AMOUNT)
                .column(t.get("export.col.energyKwh"), NUMBER).column(t.get("export.col.perSqmYear"), AMOUNT);
        for (HeatingYear h : service.heating(filter).years()) {
            table.row(h.year(), h.costs(), h.energyKwh(), h.perSqm());
        }
    }

    private void repairs(ExportTable.Builder table, Filter filter, Texts t) {
        ReportService.RepairReport report = service.repairs(filter);
        yearColumns(table, t.get("export.col.property"), report.years());
        report.properties().forEach(p -> table.row(yearRow(p.propertyName(), report.years(), p.years())));
        table.row(yearRow(t.get("export.total"), report.years(), report.totals()));
    }

    private void finances(ExportTable.Builder table, Filter filter, Texts t) {
        table.column(t.get("export.col.month"), TEXT).column(t.get("export.col.baseRent"), AMOUNT)
                .column(t.get("export.col.prepayments"), AMOUNT).column(t.get("export.col.statementBalances"), AMOUNT)
                .column(t.get("export.col.otherIncome"), AMOUNT).column(t.get("export.col.income"), AMOUNT)
                .column(t.get("export.col.expenses"), AMOUNT).column(t.get("export.col.result"), AMOUNT);
        for (FinanceMonth m : service.finances(filter).months()) {
            table.row(m.month().toString(), m.baseRent(), m.prepayments(), m.statementBalances(), m.otherIncome(),
                    m.income(), m.expenseTotal(), m.result());
        }
    }

    private static void yearColumns(ExportTable.Builder table, String first, List<Integer> years) {
        table.column(first, TEXT);
        years.forEach(y -> table.column(String.valueOf(y), AMOUNT));
    }

    private static Object[] yearRow(String label, List<Integer> years, Map<Integer, BigDecimal> values) {
        Object[] row = new Object[years.size() + 1];
        row[0] = label;
        for (int i = 0; i < years.size(); i++) {
            row[i + 1] = values.get(years.get(i));
        }
        return row;
    }

    /** Texts of the export in the language of the user. */
    private final class Texts {

        private final Locale locale;

        Texts(Locale locale) {
            this.locale = locale;
        }

        String get(String key) {
            return messages.getMessage(key, null, key, locale);
        }

        boolean german() {
            return "de".equals(locale.getLanguage());
        }
    }
}
