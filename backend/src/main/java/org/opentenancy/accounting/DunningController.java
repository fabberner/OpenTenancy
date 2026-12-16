package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.DunningRepository.Level;
import org.opentenancy.accounting.DunningRepository.Notice;
import org.opentenancy.accounting.DunningRepository.Settings;
import org.opentenancy.accounting.DunningRepository.Status;
import org.opentenancy.accounting.DunningService.OpenItem;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;

/** Open items, dunning notices and dunning settings (requirement 009). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Dunning")
class DunningController {

    private final DunningService service;
    private final LeaseBillingQuery leases;
    private final DocumentArchive documents;

    DunningController(DunningService service, LeaseBillingQuery leases, DocumentArchive documents) {
        this.service = service;
        this.leases = leases;
        this.documents = documents;
    }

    record OpenItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenantNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalOverdue,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate oldestDueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int overdueCharges,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Days since the oldest due date")
            long daysOverdue,
            @Schema(requiredMode = RequiredMode.REQUIRED) MissingRent.AgeBand ageBand,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Level of the last notice; 0 for none")
            int lastLevel,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Arrears reach the thresholds of § 543 (2) no. 3 BGB (hint only)")
            boolean terminationHint) {

        static OpenItemResponse of(OpenItem item) {
            LeasePayer l = item.lease();
            return new OpenItemResponse(l.leaseId(), l.reference(), l.propertyId(), l.propertyName(), l.unitNames(), l.tenantNames(),
                    item.totalOverdue(), item.oldestDueDate(), item.overdue().size(), item.daysOverdue(),
                    item.ageBand(), item.lastLevel(),
                    item.terminationHint());
        }

        @Override
        public String toString() {
            return "OpenItemResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    record DunningNoticeItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long chargeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openAmount) {
    }

    record DunningNoticeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "The lease; empty for a WEG unit account") Long leaseId,
            @Schema(description = "The WEG unit account (ADR-020)") Long unitAccountId,
            @Schema(description = "Lease (M-…) or unit account (W-…) reference") String leaseReference,
            @Schema(description = "Tenants, or owners of a unit account") List<String> tenantNames,
            String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int level,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            LocalDate noticeDate,
            LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal fee,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalOverdue,
            @Schema(description = "The letter, as document of the lease") Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "A unit account none of whose owners has a "
                    + "postal address: the letter goes to the property (decision 613)") boolean ownerAddressMissing,
            @Schema(description = "Language of the letter (de, en); only in the response of the approval "
                    + "(requirement 217)") String letterLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static DunningNoticeResponse of(Notice n, LeasePayer lease) {
            return new DunningNoticeResponse(n.id(), n.leaseId(), n.unitAccountId(),
                    lease == null ? null : lease.reference(), lease == null ? null : lease.tenantNames(),
                    lease == null ? null : lease.propertyName(), n.level(), n.status(), n.noticeDate(), n.deadline(),
                    n.fee(), n.totalOverdue(), n.documentId(), false, null, n.version());
        }

        static DunningNoticeResponse of(Notice n, DunningService.Payer owners, boolean ownerAddressMissing) {
            return new DunningNoticeResponse(n.id(), null, n.unitAccountId(), owners.reference(), owners.names(),
                    null, n.level(), n.status(), n.noticeDate(), n.deadline(), n.fee(), n.totalOverdue(),
                    n.documentId(), ownerAddressMissing, null, n.version());
        }

        DunningNoticeResponse withLetterLanguage(String language) {
            return new DunningNoticeResponse(id, leaseId, unitAccountId, leaseReference, tenantNames, propertyName,
                    level, status, noticeDate, deadline, fee, totalOverdue, documentId, ownerAddressMissing, language,
                    version);
        }

        @Override
        public String toString() {
            return "DunningNoticeResponse[id=" + id + ", redacted]";
        }
    }

    record DunningEmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DunningNoticeResponse notice,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tenants who got no email (send by post)")
            List<String> withoutEmail) {

        @Override
        public String toString() {
            return "DunningEmailResponse[redacted]";
        }
    }

    record VersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record DunningLevelDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(3) Integer level,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.00") @Digits(integer = 10,
                    fraction = 2) BigDecimal fee,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(60) Integer deadlineDays) {
    }

    record DunningSettingsDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.00") @Digits(integer = 10,
                    fraction = 2) BigDecimal minimumAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(0) @Max(60) Integer graceDays,
            @Schema(description = "Days after the due date until rent counts as missing (requirement 066); "
                    + "empty: unchanged") @Min(0) @Max(15) Integer rentMissingAfterDays,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(min = 3, max = 3)
            List<@Valid @NotNull DunningLevelDto> levels,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "-1 before the settings were first saved")
            @NotNull Integer version) {

        static DunningSettingsDto of(Settings s) {
            return new DunningSettingsDto(s.minimumAmount(), s.graceDays(), s.rentMissingAfterDays(), s.levels().stream()
                    .map(l -> new DunningLevelDto(l.level(), l.name(), l.fee(), l.deadlineDays())).toList(), s.version());
        }
    }

    record DunningProposalResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int drafts) {
    }

    record OpenItemPropertyTotalResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int leases,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalOverdue) {
    }

    record OpenItemTotalsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Per property, sorted by name")
            List<OpenItemPropertyTotalResponse> properties,
            @Schema(requiredMode = RequiredMode.REQUIRED) int leases,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalOverdue) {

        static OpenItemTotalsResponse of(OpenItemFilter.Totals totals) {
            return new OpenItemTotalsResponse(totals.properties().stream()
                    .map(p -> new OpenItemPropertyTotalResponse(p.propertyId(), p.propertyName(), p.leases(),
                            p.totalOverdue()))
                    .toList(), totals.leases(), totals.totalOverdue());
        }
    }

    @GetMapping("/open-items")
    @Operation(operationId = "listOpenItems", summary = "Leases with missing charges, filtered, sorted and paged",
            description = "Sort fields: totalOverdue (default, highest first), daysOverdue.")
    PageResponse<OpenItemResponse> openItems(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @Parameter(description = "Level of the last notice; 0 for leases without a notice")
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) MissingRent.AgeBand ageBand) {
        List<OpenItem> items = OpenItemFilter.sorted(
                service.openItems(new OpenItemFilter(propertyId, level, ageBand)), query.sort());
        List<OpenItemResponse> page = items.stream().skip(query.offset()).limit(query.size())
                .map(OpenItemResponse::of).toList();
        return PageResponse.of(page, query, items.size());
    }

    @GetMapping("/open-items/totals")
    @Operation(operationId = "listOpenItemTotals",
            summary = "The missing amount per property and in total, with the filters of the open items")
    OpenItemTotalsResponse openItemTotals(@RequestParam(required = false) Long propertyId,
            @Parameter(description = "Level of the last notice; 0 for leases without a notice")
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) MissingRent.AgeBand ageBand) {
        return OpenItemTotalsResponse.of(
                OpenItemFilter.totals(service.openItems(new OpenItemFilter(propertyId, level, ageBand))));
    }

    @GetMapping("/dunning-notices")
    @Operation(operationId = "listDunningNotices",
            summary = "Dunning notices, filterable by status, lease, level, property and notice date (from, to)",
            description = "Searches payment reference and tenant names (q). Sortable by createdAt, noticeDate, "
                    + "totalOverdue, level.")
    PageResponse<DunningNoticeResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Status status, @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) @Min(1) @Max(9) Integer level,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        PageResponse<Notice> page = service.list(
                new DunningRepository.NoticeFilter(status, leaseId, level, propertyId, from, to), query);
        List<Long> ids = page.items().stream().map(Notice::leaseId).filter(java.util.Objects::nonNull).distinct()
                .toList();
        Map<Long, LeasePayer> payers = ids.isEmpty() ? Map.of() : leases.payers(ids);
        return page.map(n -> n.leaseId() == null ? unitAccountResponse(n)
                : DunningNoticeResponse.of(n, payers.get(n.leaseId())));
    }

    @GetMapping("/dunning-notices/{id}/items")
    @Operation(operationId = "listDunningNoticeItems", summary = "The overdue charges a notice lists")
    List<DunningNoticeItemResponse> items(@PathVariable long id) {
        return service.items(id).stream().map(i -> new DunningNoticeItemResponse(i.chargeId(), i.openAmount())).toList();
    }

    @PostMapping("/dunning-notices/proposals")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "proposeDunningNotices", summary = "Create or update the dunning drafts now")
    DunningProposalResponse propose() {
        return new DunningProposalResponse(service.propose());
    }

    @PostMapping("/dunning-notices/{id}/approve")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "approveDunningNotice",
            summary = "Approve a draft: creates the fee charge and the letter (PDF document of the lease)")
    DunningNoticeResponse approve(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        DunningService.Approved approved = service.approve(id, request.version());
        return response(approved.notice()).withLetterLanguage(approved.letterLanguage().code());
    }

    @PostMapping("/dunning-notices/{id}/email")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "emailDunningNotice", summary = "Email the letter of an approved notice to the tenants")
    DunningEmailResponse email(@PathVariable long id) {
        DunningService.Emailed emailed = service.email(id);
        return new DunningEmailResponse(response(emailed.notice()), emailed.withoutEmail());
    }

    @PostMapping("/dunning-notices/{id}/discard")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "discardDunningNotice", summary = "Discard a draft")
    DunningNoticeResponse discard(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.discard(id, request.version()));
    }

    @PostMapping("/dunning-notices/{id}/cancel")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "cancelDunningNotice", summary = "Cancel an approved notice; its fee is reversed")
    DunningNoticeResponse cancel(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.cancel(id, request.version()));
    }

    @GetMapping(path = "/dunning-notices/letters", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadDunningLetters", summary = "The letters of several notices as one PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letters(@RequestParam @NotEmpty @Size(max = 100) List<Long> ids) {
        List<byte[]> pdfs = service.letterDocuments(ids).stream().map(documents::read).toList();
        byte[] merged = DunningService.merge(pdfs);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("Mahnungen.pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(merged);
    }

    @GetMapping("/dunning-settings")
    @Operation(operationId = "getDunningSettings", summary = "Levels, fees, deadlines and thresholds")
    DunningSettingsDto settings() {
        return DunningSettingsDto.of(service.settings());
    }

    @PutMapping("/dunning-settings")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "updateDunningSettings", summary = "Change levels, fees, deadlines and thresholds")
    DunningSettingsDto saveSettings(@Valid @RequestBody DunningSettingsDto request) {
        service.saveSettings(request.version(), request.minimumAmount(), request.graceDays(),
                request.rentMissingAfterDays(), request.levels().stream()
                .map(l -> new Level(l.level(), l.name().strip(), l.fee(), l.deadlineDays())).toList());
        return DunningSettingsDto.of(service.settings());
    }

    private DunningNoticeResponse unitAccountResponse(Notice notice) {
        return DunningNoticeResponse.of(notice, service.owners(notice.unitAccountId()),
                service.ownerAddressMissing(notice.unitAccountId()));
    }

    private DunningNoticeResponse response(Notice notice) {
        if (notice.leaseId() == null) {
            return unitAccountResponse(notice);
        }
        return DunningNoticeResponse.of(notice, leases.payers(List.of(notice.leaseId())).get(notice.leaseId()));
    }
}
