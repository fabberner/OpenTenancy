package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.opentenancy.accounting.MonthlyOwnerReportRepository.BillLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.InspectionLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.LeaseLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.ListingLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.PayoutLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.TicketLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.VacancyLine;
import org.opentenancy.accounting.MonthlyOwnerReportService.Candidate;
import org.opentenancy.accounting.MonthlyOwnerReportService.Report;
import org.opentenancy.accounting.MonthlyOwnerReportService.Section;
import org.opentenancy.accounting.MonthlyOwnerReportService.Totals;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Monthly owner reports (requirement 186, decisions 536–539): the owners of a month with the state of their report,
 * the preview of the current figures (JSON and PDF), creating the missing reports, and the switches per owner and for
 * the organization. Administrators and managers only (`MASTER_DATA_WRITE`).
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/owner-reports")
@Tag(name = "Owner reports")
@PreAuthorize(Permissions.MASTER_DATA_WRITE)
class MonthlyOwnerReportController {

    private final MonthlyOwnerReportService service;

    MonthlyOwnerReportController(MonthlyOwnerReportService service) {
        this.service = service;
    }

    record OwnerReportCandidateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ownerName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> properties,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The owner switched the report off")
            boolean switchedOff,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean portalAccess,
            Instant createdAt,
            @Schema(description = "PORTAL, EMAIL or NONE once created") String delivery,
            Long documentId) {

        static OwnerReportCandidateResponse of(Candidate c) {
            return new OwnerReportCandidateResponse(c.contactId(), c.ownerName(), c.properties(), c.switchedOff(),
                    c.portalAccess(), c.report().map(r -> r.createdAt()).orElse(null),
                    c.report().map(r -> r.delivery()).orElse(null), c.report().map(r -> r.documentId()).orElse(null));
        }

        @Override
        public String toString() {
            return "OwnerReportCandidateResponse[contactId=" + contactId + ", redacted]";
        }
    }

    record OwnerReportsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) YearMonth period,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Created automatically on the 5th")
            boolean enabled,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportCandidateResponse> owners) {
    }

    record OwnerReportLeaseLine(@Schema(requiredMode = RequiredMode.REQUIRED) String lease,
            @Schema(requiredMode = RequiredMode.REQUIRED) String units,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal target,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal received,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal arrears) {

        static OwnerReportLeaseLine of(LeaseLine l) {
            return new OwnerReportLeaseLine(l.reference(), l.units(), l.target(), l.received(), l.arrears());
        }
    }

    record OwnerReportVacancyLine(@Schema(requiredMode = RequiredMode.REQUIRED) String unit,
            @Schema(requiredMode = RequiredMode.REQUIRED) int days) {

        static OwnerReportVacancyLine of(VacancyLine v) {
            return new OwnerReportVacancyLine(v.unit(), v.days());
        }
    }

    record OwnerReportTicketLine(@Schema(requiredMode = RequiredMode.REQUIRED) int number,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean opened,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean closed,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal costs) {

        static OwnerReportTicketLine of(TicketLine t) {
            return new OwnerReportTicketLine(t.number(), t.title(), t.status(), t.opened(), t.closed(), t.costs());
        }
    }

    record OwnerReportBillLine(@Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date, String costType,
            String description, @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {

        static OwnerReportBillLine of(BillLine b) {
            return new OwnerReportBillLine(b.date(), b.costType(), b.description(), b.amount());
        }
    }

    record OwnerReportInspectionLine(@Schema(requiredMode = RequiredMode.REQUIRED) String name, String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate due) {

        static OwnerReportInspectionLine of(InspectionLine i) {
            return new OwnerReportInspectionLine(i.name(), i.place(), i.due());
        }
    }

    record OwnerReportListingLine(String title, @Schema(requiredMode = RequiredMode.REQUIRED) String unit,
            @Schema(requiredMode = RequiredMode.REQUIRED) String status, LocalDate availableFrom, LocalDate letOn) {

        static OwnerReportListingLine of(ListingLine l) {
            return new OwnerReportListingLine(l.title(), l.unit(), l.status(), l.availableFrom(), l.letOn());
        }
    }

    record OwnerReportPayoutLine(@Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {

        static OwnerReportPayoutLine of(PayoutLine p) {
            return new OwnerReportPayoutLine(p.date(), p.amount());
        }
    }

    record OwnerReportSection(
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            Long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareDenominator,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate to,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportLeaseLine> leases,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportVacancyLine> vacancy,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportTicketLine> tickets,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportBillLine> bills,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal billsTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Bills times the share of the property")
            BigDecimal billsShare,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportInspectionLine> inspections,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportListingLine> listings,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportPayoutLine> payouts) {

        static OwnerReportSection of(Section s) {
            return new OwnerReportSection(s.title(), s.scope().propertyId(), s.scope().unitId(),
                    s.scope().shareNumerator(), s.scope().shareDenominator(), s.scope().from(), s.scope().to(),
                    s.leases().stream().map(OwnerReportLeaseLine::of).toList(),
                    s.vacancy().stream().map(OwnerReportVacancyLine::of).toList(),
                    s.tickets().stream().map(OwnerReportTicketLine::of).toList(),
                    s.bills().stream().map(OwnerReportBillLine::of).toList(), s.billsTotal(), s.billsShare(),
                    s.inspections().stream().map(OwnerReportInspectionLine::of).toList(),
                    s.listings().stream().map(OwnerReportListingLine::of).toList(),
                    s.payouts().stream().map(OwnerReportPayoutLine::of).toList());
        }
    }

    record OwnerReportTotals(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal target,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal received,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal arrears,
            @Schema(requiredMode = RequiredMode.REQUIRED) int vacancyDays,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal ticketCosts,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal bills,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal payouts) {

        static OwnerReportTotals of(Totals t) {
            return new OwnerReportTotals(t.target(), t.received(), t.arrears(), t.vacancyDays(), t.ticketCosts(),
                    t.bills(), t.payouts());
        }
    }

    record OwnerReportResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ownerName,
            @Schema(requiredMode = RequiredMode.REQUIRED) YearMonth period,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerReportSection> sections,
            @Schema(requiredMode = RequiredMode.REQUIRED) OwnerReportTotals totals) {

        static OwnerReportResponse of(Report r) {
            return new OwnerReportResponse(r.contactId(), r.ownerName(), r.period(),
                    r.sections().stream().map(OwnerReportSection::of).toList(), OwnerReportTotals.of(r.totals()));
        }

        @Override
        public String toString() {
            return "OwnerReportResponse[contactId=" + contactId + ", period=" + period + "]";
        }
    }

    record OwnerReportSwitch(@NotNull Boolean enabled) {
    }

    record OwnerReportsCreated(@Schema(requiredMode = RequiredMode.REQUIRED) int created) {
    }

    @GetMapping
    @Operation(operationId = "listOwnerReports",
            summary = "The owners of a month (default: the previous one) with the state of their report")
    OwnerReportsResponse list(@RequestParam(required = false) YearMonth period) {
        YearMonth month = period == null ? service.previousMonth() : period;
        return new OwnerReportsResponse(month, service.enabled(),
                service.candidates(month).stream().map(OwnerReportCandidateResponse::of).toList());
    }

    @GetMapping("/preview")
    @Operation(operationId = "previewOwnerReport", summary = "The figures of an owner's report as of now")
    OwnerReportResponse preview(@RequestParam long contactId, @RequestParam YearMonth period) {
        return OwnerReportResponse.of(service.report(contactId, period));
    }

    @GetMapping(path = "/preview.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "previewOwnerReportPdf", summary = "The PDF of an owner's report as of now",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> previewPdf(@RequestParam long contactId, @RequestParam YearMonth period) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("Eigentuemerbericht-" + period + ".pdf").build().toString())
                .body(service.preview(contactId, period));
    }

    @PostMapping("/{period}")
    @Operation(operationId = "createOwnerReports",
            summary = "Create the missing reports of the month now and share or send them")
    OwnerReportsCreated create(@PathVariable YearMonth period) {
        return new OwnerReportsCreated(service.create(period));
    }

    @PutMapping("/settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "setOwnerReportsEnabled", summary = "Create the reports automatically on the 5th, or not")
    void setEnabled(@Valid @RequestBody OwnerReportSwitch body) {
        service.setEnabled(body.enabled());
    }

    @PutMapping("/owners/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "setOwnerMonthlyReport", summary = "Switch the monthly report of an owner on or off")
    void setOwner(@PathVariable long contactId, @Valid @RequestBody OwnerReportSwitch body) {
        service.setMonthlyReport(contactId, body.enabled());
    }
}
