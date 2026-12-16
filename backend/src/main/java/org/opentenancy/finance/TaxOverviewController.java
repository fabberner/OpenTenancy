package org.opentenancy.finance;

import static org.opentenancy.shared.export.ExportTable.Type.AMOUNT;
import static org.opentenancy.shared.export.ExportTable.Type.DATE;
import static org.opentenancy.shared.export.ExportTable.Type.TEXT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

import org.opentenancy.finance.TaxOverviewService.Item;
import org.opentenancy.finance.TaxOverviewService.Line;
import org.opentenancy.finance.TaxOverviewService.TaxOverview;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.export.ExportFormat;
import org.opentenancy.shared.export.ExportLog;
import org.opentenancy.shared.export.ExportResponses;
import org.opentenancy.shared.export.ExportTable;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.MessageSource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tax overview (requirement 071): read with FINANCE_READ, exported with REPORT_EXPORT, depreciation data changed with
 * ACCOUNTING_WRITE.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/tax-overview")
@Tag(name = "Tax overview")
@PreAuthorize(Permissions.FINANCE_READ)
@Validated
class TaxOverviewController {

    private final TaxOverviewService service;
    private final ExportLog exportLog;
    private final MessageSource messages;
    private final Clock clock;

    TaxOverviewController(TaxOverviewService service, ExportLog exportLog, MessageSource messages, Clock clock) {
        this.service = service;
        this.exportLog = exportLog;
        this.messages = messages;
        this.clock = clock;
    }

    @GetMapping
    @Operation(operationId = "getTaxOverview",
            summary = "Income and expenses of a property and year for the tax return (Anlage V), by payment date")
    TaxOverview overview(@RequestParam @Min(2000) @Max(2100) int year, @RequestParam long propertyId,
            @Parameter(description = "Co-owner; empty: the organization") @RequestParam(required = false)
            Long ownerId) {
        return service.overview(year, propertyId, ownerId);
    }

    @GetMapping(path = "/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Transactional
    @Operation(operationId = "exportTaxOverview", summary = "The tax overview with every amount as Excel or CSV")
    ResponseEntity<byte[]> export(@RequestParam @Min(2000) @Max(2100) int year, @RequestParam long propertyId,
            @RequestParam(required = false) Long ownerId, @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @Parameter(description = "de or en") @RequestParam(required = false) String language) {
        TaxOverview overview = service.overview(year, propertyId, ownerId);
        Locale locale = ExportResponses.locale(language);
        ExportTable table = table(overview, locale);
        exportLog.record("TAX_OVERVIEW", format, "year=" + year + ", propertyId=" + propertyId
                + (ownerId == null ? "" : ", ownerId=" + ownerId), table.rows().size());
        return ExportResponses.file(table, format, locale, "tax-overview-" + year, LocalDate.now(clock));
    }

    ExportTable table(TaxOverview overview, Locale locale) {
        ExportTable.Builder table = ExportTable.builder(text("export.tax.title", locale))
                .filter(text("export.filter.property", locale) + ": " + overview.propertyName())
                .filter(text("export.filter.year", locale) + ": " + overview.year());
        if (overview.ownerName() != null) {
            table.filter(text("export.filter.owner", locale) + ": " + overview.ownerName());
        }
        table.filter(text("export.tax.hint", locale))
                .column(text("export.tax.line", locale), TEXT).column(text("export.col.date", locale), DATE)
                .column(text("export.col.description", locale), TEXT).column(text("export.col.amount", locale), AMOUNT);
        for (Line line : overview.lines()) {
            String label = text("export.tax." + line.kind().name(), locale);
            for (Item item : line.items()) {
                String description = "MODERNIZATION".equals(item.text()) ? text("export.tax.modernization", locale)
                        : item.text();
                table.row(label, item.date(), description, item.amount());
            }
            table.row(label + " – " + text("export.total", locale), null, null, line.amount());
        }
        table.row(text("export.tax.income", locale), null, null, overview.totalIncome());
        table.row(text("export.tax.expenses", locale), null, null, overview.totalExpenses());
        table.row(text("export.tax.result", locale), null, null, overview.result());
        return table.build();
    }

    private String text(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    record DepreciationRequest(@NotNull LocalDate acquisitionDate,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal acquisitionCost,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal landShareAmount,
            @Min(1000) @Max(2100) Integer completionYear,
            @Schema(description = "Empty: suggested by the year of completion") @DecimalMin("0.001")
            @DecimalMax("20.000") @Digits(integer = 2, fraction = 3) BigDecimal ratePercent,
            @Schema(description = "Empty: acquisition cost minus land share") @DecimalMin("0.00")
            @Digits(integer = 12, fraction = 2) BigDecimal basisOverride,
            @Schema(description = "Empty for new data") Integer version) {
    }

    @PutMapping("/buildings/{buildingId}/depreciation")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "saveBuildingDepreciation", summary = "Saves the depreciation data of a building")
    ResponseEntity<Void> saveDepreciation(@PathVariable long buildingId,
            @Valid @RequestBody DepreciationRequest request) {
        service.saveDepreciation(buildingId, request.version(), new Depreciation.Data(request.acquisitionDate(),
                request.acquisitionCost(), request.landShareAmount(), request.completionYear(), request.ratePercent(),
                request.basisOverride()));
        return ResponseEntity.noContent().build();
    }
}
