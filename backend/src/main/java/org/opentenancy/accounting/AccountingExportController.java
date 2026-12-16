package org.opentenancy.accounting;

import static org.opentenancy.shared.export.ExportTable.Type.AMOUNT;
import static org.opentenancy.shared.export.ExportTable.Type.DATE;
import static org.opentenancy.shared.export.ExportTable.Type.NUMBER;
import static org.opentenancy.shared.export.ExportTable.Type.TEXT;

import java.time.LocalDate;
import java.util.Locale;

import org.opentenancy.accounting.BillRepository.BillView;
import org.opentenancy.accounting.DunningService.OpenItem;
import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.export.ExportFormat;
import org.opentenancy.shared.export.ExportResponses;
import org.opentenancy.shared.export.ExportTable;
import org.opentenancy.shared.export.Exports;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bills, payments and open items as Excel or CSV with the filters and sorting of the screens (requirement 069).
 * Payments without the IBAN of the sender: the export contains what the list shows.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Exports")
class AccountingExportController {

    private final BillService bills;
    private final PaymentService payments;
    private final DunningService dunning;
    private final Exports exports;

    AccountingExportController(BillService bills, PaymentService payments, DunningService dunning, Exports exports) {
        this.bills = bills;
        this.payments = payments;
        this.dunning = dunning;
        this.exports = exports;
    }

    @GetMapping(path = "/bills/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Transactional
    @Operation(operationId = "exportBills", summary = "The bill list as Excel or CSV")
    ResponseEntity<byte[]> bills(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId, @RequestParam(required = false) Long costTypeId,
            @RequestParam(required = false) Integer year, @RequestParam(required = false) BillStatus status,
            @RequestParam(required = false) Long ticketId,
            @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @RequestParam(required = false) String language) {
        Locale locale = ExportResponses.locale(language);
        ExportTable.Builder table = exports.table("BILLS", locale)
                .column(text("export.col.invoiceDate", locale), DATE)
                .column(text("export.col.property", locale), TEXT)
                .column(text("export.col.units", locale), TEXT)
                .column(text("export.col.vendor", locale), TEXT)
                .column(text("export.col.costType", locale), TEXT)
                .column(text("export.col.invoiceNumber", locale), TEXT)
                .column(text("export.col.start", locale), DATE)
                .column(text("export.col.end", locale), DATE)
                .column(text("export.col.grossAmount", locale), AMOUNT)
                .column(text("export.col.apportionable", locale), AMOUNT)
                .column(text("export.col.paidDate", locale), DATE)
                .column(text("export.col.status", locale), TEXT)
                .column(text("export.col.description", locale), TEXT);
        if (year != null) {
            table.filter(text("export.filter.year", locale) + ": " + year);
        }
        for (BillView b : bills.list(new BillRepository.Filter(propertyId, costTypeId, year, status, ticketId),
                Exports.allRows(query)).items()) {
            table.row(b.invoiceDate(), b.propertyName(), b.scopeName(), b.vendorName(), b.costTypeName(),
                    b.invoiceNumber(), b.servicePeriodFrom(), b.servicePeriodTo(), b.grossAmount(),
                    b.apportionableAmount(), b.paidDate(), b.status().name(), b.description());
        }
        return exports.file("BILLS", table.build(), format, locale, "bills",
                "propertyId=" + propertyId + "; costTypeId=" + costTypeId + "; year=" + year + "; status=" + status);
    }

    @GetMapping(path = "/payments/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Transactional
    @Operation(operationId = "exportPayments", summary = "The payment list as Excel or CSV")
    ResponseEntity<byte[]> payments(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) PaymentDirection direction,
            @RequestParam(required = false) Long bankAccountId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @RequestParam(required = false) String language) {
        Locale locale = ExportResponses.locale(language);
        ExportTable.Builder table = exports.table("PAYMENTS", locale)
                .column(text("export.col.bookingDate", locale), DATE)
                .column(text("export.col.amount", locale), AMOUNT)
                .column(text("export.col.direction", locale), TEXT)
                .column(text("export.col.counterparty", locale), TEXT)
                .column(text("export.col.purpose", locale), TEXT)
                .column(text("export.col.status", locale), TEXT);
        for (Payment p : payments.list(new PaymentRepository.Filter(status, direction, bankAccountId, null, null,
                from, to, propertyId), Exports.allRows(query)).items()) {
            table.row(p.bookingDate(), p.amount(), p.direction().name(), p.counterpartyName(), p.purpose(),
                    p.status().name());
        }
        return exports.file("PAYMENTS", table.build(), format, locale, "payments",
                "status=" + status + "; direction=" + direction + "; from=" + from + "; to=" + to);
    }

    @GetMapping(path = "/open-items/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Operation(operationId = "exportOpenItems", summary = "The open items as Excel or CSV")
    ResponseEntity<byte[]> openItems(@RequestParam(defaultValue = "XLSX") ExportFormat format,
            @RequestParam(required = false) String language, @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Integer level, @RequestParam(required = false) MissingRent.AgeBand ageBand,
            @RequestParam(required = false) String sort) {
        Locale locale = ExportResponses.locale(language);
        ExportTable.Builder table = exports.table("OPEN_ITEMS", locale)
                .column(text("export.col.lease", locale), TEXT)
                .column(text("export.col.tenants", locale), TEXT)
                .column(text("export.col.property", locale), TEXT)
                .column(text("export.col.units", locale), TEXT)
                .column(text("export.col.missing", locale), AMOUNT)
                .column(text("export.col.oldestDue", locale), DATE)
                .column(text("export.col.daysOverdue", locale), NUMBER)
                .column(text("export.col.ageBand", locale), TEXT)
                .column(text("export.col.lastLevel", locale), NUMBER);
        for (OpenItem item : OpenItemFilter.sorted(
                dunning.openItems(new OpenItemFilter(propertyId, level, ageBand)), sort)) {
            table.row(item.lease().reference(), String.join("; ", item.lease().tenantNames()),
                    item.lease().propertyName(), String.join(", ", item.lease().unitNames()), item.totalOverdue(),
                    item.oldestDueDate(), item.daysOverdue(), text("export.band." + item.ageBand(), locale),
                    item.lastLevel());
        }
        return exports.file("OPEN_ITEMS", table.build(), format, locale, "open-items",
                "propertyId=" + propertyId + "; level=" + level + "; ageBand=" + ageBand + "; sort=" + sort);
    }

    private String text(String key, Locale locale) {
        return exports.text(key, locale);
    }
}
