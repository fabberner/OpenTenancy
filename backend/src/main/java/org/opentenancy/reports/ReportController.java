package org.opentenancy.reports;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.reports.ReportService.ArrearsReport;
import org.opentenancy.reports.ReportService.CostReport;
import org.opentenancy.reports.ReportService.DashboardCharts;
import org.opentenancy.reports.ReportService.FinanceReport;
import org.opentenancy.reports.ReportService.Filter;
import org.opentenancy.reports.ReportService.HeatingReport;
import org.opentenancy.reports.ReportService.PerUnitReport;
import org.opentenancy.reports.ReportService.ReceivedReport;
import org.opentenancy.reports.ReportService.RentRollRow;
import org.opentenancy.reports.ReportService.RepairReport;
import org.opentenancy.reports.ReportService.TurnoverReport;
import org.opentenancy.reports.ReportService.VacancyReport;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.export.ExportFormat;
import org.opentenancy.shared.export.ExportLog;
import org.opentenancy.shared.export.ExportResponses;
import org.opentenancy.shared.export.ExportTable;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reports (requirement 068): every staff role reads them; the finance report needs {@code FINANCE_READ} (decision
 * 236). Periods are months {@code YYYY-MM}; yearly reports use the years of the period.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/reports")
@Tag(name = "Reports")
class ReportController {

    /** Longest period of a report: ten years. */
    private static final int MAX_MONTHS = 120;

    private final ReportService service;
    private final ReportExports exports;
    private final ExportLog exportLog;

    ReportController(ReportService service, ReportExports exports, ExportLog exportLog) {
        this.service = service;
        this.exports = exports;
        this.exportLog = exportLog;
    }

    @GetMapping("/letting/vacancy")
    @Operation(operationId = "getVacancyReport", summary = "Vacancy rate and lost base rent per month")
    VacancyReport vacancy(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId,
            @Parameter(description = "YYYY-MM, default 23 months before the current one")
            @RequestParam(required = false) String from,
            @Parameter(description = "YYYY-MM, default the current month") @RequestParam(required = false) String to) {
        return service.vacancy(monthly(propertyId, ownerId, from, to, 23));
    }

    @GetMapping("/letting/turnover")
    @Operation(operationId = "getTurnoverReport", summary = "Move-outs, turnover rate and tenure per year")
    TurnoverReport turnover(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.turnover(yearly(propertyId, ownerId, from, to));
    }

    @GetMapping("/rents/roll")
    @Operation(operationId = "getRentRoll", summary = "Current rent per lease and the vacant units")
    List<RentRollRow> rentRoll(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId) {
        return service.rentRoll(monthly(propertyId, ownerId, null, null, 0));
    }

    @GetMapping("/rents/received")
    @Operation(operationId = "getReceivedReport",
            summary = "Expected and received rent per month and per lease (in time, late, missing)")
    ReceivedReport received(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.received(monthly(propertyId, ownerId, from, to, 11));
    }

    @GetMapping("/rents/arrears")
    @Operation(operationId = "getArrearsReport", summary = "Missing rent by age band and lease")
    ArrearsReport arrears(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId) {
        return service.arrears(monthly(propertyId, ownerId, null, null, 0));
    }

    @GetMapping("/costs/operating")
    @Operation(operationId = "getOperatingCostReport", summary = "Operating and heating costs per year and cost type")
    CostReport operatingCosts(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.operatingCosts(yearly(propertyId, ownerId, from, to));
    }

    @GetMapping("/costs/per-unit")
    @Operation(operationId = "getCostsPerUnitReport",
            summary = "Operating costs per let unit and year from final utility statements")
    PerUnitReport costsPerUnit(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.costsPerUnit(yearly(propertyId, ownerId, from, to));
    }

    @GetMapping("/costs/heating")
    @Operation(operationId = "getHeatingReport", summary = "Heating costs and energy per year")
    HeatingReport heating(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.heating(yearly(propertyId, ownerId, from, to));
    }

    @GetMapping("/costs/repairs")
    @Operation(operationId = "getRepairReport", summary = "Maintenance costs per year and the largest bills")
    RepairReport repairs(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.repairs(yearly(propertyId, ownerId, from, to));
    }

    @GetMapping("/finances")
    @PreAuthorize(Permissions.FINANCE_READ)
    @Operation(operationId = "getFinanceReport", summary = "Income and expenses per month by payment date")
    FinanceReport finances(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.finances(monthly(propertyId, ownerId, from, to, 11));
    }

    @GetMapping(path = "/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Operation(operationId = "exportReport", summary = "A report as Excel or CSV with the filters of the screen")
    ResponseEntity<byte[]> export(@RequestParam ReportExports.Kind kind,
            @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @Parameter(description = "de or en") @RequestParam(required = false) String language,
            @RequestParam(required = false) Long propertyId, @RequestParam(required = false) Long ownerId,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            UserAuthentication authentication) {
        if (kind == ReportExports.Kind.FINANCES && !authentication.user().has(Permission.FINANCE_READ)) {
            throw new AccessDeniedException("FINANCE_READ");
        }
        Filter filter = switch (kind) {
            case VACANCY -> monthly(propertyId, ownerId, from, to, 23);
            case RECEIVED, FINANCES -> monthly(propertyId, ownerId, from, to, 11);
            case RENT_ROLL, ARREARS -> monthly(propertyId, ownerId, null, null, 0);
            default -> yearly(propertyId, ownerId, from, to);
        };
        Locale locale = ExportResponses.locale(language);
        ExportTable table = exports.table(kind, filter, locale);
        ExportResponses.requireRows(table.rows().size());
        exportLog.record("REPORT_" + kind.name(), format, exports.describe(filter, Locale.ENGLISH),
                table.rows().size());
        return ExportResponses.file(table, format, locale, kind.fileName(), service.today());
    }

    @GetMapping("/dashboard")
    @Operation(operationId = "getDashboardCharts",
            summary = "Vacancy and income/expenses (or expected/received rent) of the last 12 months")
    DashboardCharts dashboard(@RequestParam(required = false) Long propertyId, UserAuthentication authentication) {
        return service.dashboard(propertyId, authentication.user().has(Permission.FINANCE_READ));
    }

    private Filter monthly(Long propertyId, Long ownerId, String from, String to, int defaultMonthsBack) {
        YearMonth end = to == null ? YearMonth.from(service.today()) : month("to", to);
        YearMonth start = from == null ? end.minusMonths(defaultMonthsBack) : month("from", from);
        return checked(new Filter(propertyId, ownerId, start, end));
    }

    /** Yearly reports: by default the last five calendar years including the current one. */
    private Filter yearly(Long propertyId, Long ownerId, String from, String to) {
        int year = service.today().getYear();
        YearMonth end = to == null ? YearMonth.of(year, 12) : month("to", to);
        YearMonth start = from == null ? YearMonth.of(end.getYear() - 4, 1) : month("from", from);
        return checked(new Filter(propertyId, ownerId, YearMonth.of(start.getYear(), 1),
                YearMonth.of(end.getYear(), 12)));
    }

    private static Filter checked(Filter filter) {
        if (filter.from().isAfter(filter.to())) {
            throw new FieldValidationException("to", "ValidPeriod");
        }
        if (filter.from().plusMonths(MAX_MONTHS).isBefore(filter.to())) {
            throw new FieldValidationException("from", "PeriodTooLong");
        }
        return filter;
    }

    private static YearMonth month(String field, String value) {
        try {
            return YearMonth.parse(value);
        } catch (DateTimeParseException _) {
            throw new FieldValidationException(field, "Pattern");
        }
    }
}
