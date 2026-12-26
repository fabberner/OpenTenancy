package org.opentenancy.accounting;

import static org.opentenancy.shared.export.ExportTable.Type.AMOUNT;
import static org.opentenancy.shared.export.ExportTable.Type.TEXT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.DepositRepository.Deduction;
import org.opentenancy.accounting.DepositService.Account;
import org.opentenancy.accounting.DepositService.Row;
import org.opentenancy.accounting.DepositService.SettlementInput;
import org.opentenancy.accounting.DepositService.Status;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.banking.ValidIban;
import org.opentenancy.shared.export.ExportFormat;
import org.opentenancy.shared.export.ExportLog;
import org.opentenancy.shared.export.ExportResponses;
import org.opentenancy.shared.export.ExportTable;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.MessageSource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Deposits (requirement 072): the overview for all staff, interest with MASTER_DATA_WRITE or ACCOUNTING_WRITE, the
 * settlement drafted with ACCOUNTING_WRITE and finalized or released with ACCOUNTING_APPROVE.
 */
@RestController
@Tag(name = "Deposits")
class DepositController {

    private static final String LEASE_DEPOSIT = ApiPaths.BASE + "/leases/{leaseId}/deposit";

    private final DepositService service;
    private final ExportLog exportLog;
    private final MessageSource messages;

    DepositController(DepositService service, ExportLog exportLog, MessageSource messages) {
        this.service = service;
        this.exportLog = exportLog;
        this.messages = messages;
    }

    // Overview

    record DepositRowResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenantNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal received,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interest,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Still held: 0 once repaid or kept, the retention of a final settlement")
            BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status) {

        static DepositRowResponse of(Row r) {
            return new DepositRowResponse(r.deposit().leaseId(), r.deposit().leaseReference(),
                    r.deposit().propertyId(), r.deposit().propertyName(), r.unitNames(), r.tenantNames(),
                    r.deposit().type(), r.deposit().amount(), r.received(), r.interest(), r.balance(), r.status());
        }

        @Override
        public String toString() {
            return "DepositRowResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    record PropertyDepositSums(
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal received,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interest,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance) {
    }

    record DepositOverviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DepositRowResponse> deposits,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PropertyDepositSums> properties) {
    }

    @GetMapping(ApiPaths.BASE + "/deposits")
    @Operation(operationId = "listDeposits", summary = "All deposits with status and the sums per property")
    DepositOverviewResponse overview(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Status status) {
        List<Row> rows = service.overview(propertyId, status);
        return new DepositOverviewResponse(rows.stream().map(DepositRowResponse::of).toList(), sums(rows));
    }

    static List<PropertyDepositSums> sums(List<Row> rows) {
        Map<Long, PropertyDepositSums> sums = new LinkedHashMap<>();
        for (Row r : rows) {
            sums.merge(r.deposit().propertyId(), new PropertyDepositSums(r.deposit().propertyId(),
                    r.deposit().propertyName(), r.deposit().amount(), r.received(), r.interest(), r.balance()),
                    (a, b) -> new PropertyDepositSums(a.propertyId(), a.propertyName(), a.amount().add(b.amount()),
                            a.received().add(b.received()), a.interest().add(b.interest()),
                            a.balance().add(b.balance())));
        }
        return List.copyOf(sums.values());
    }

    @GetMapping(path = ApiPaths.BASE + "/deposits/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Transactional
    @Operation(operationId = "exportDeposits", summary = "The deposit overview as Excel or CSV with its filters")
    ResponseEntity<byte[]> export(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Status status, @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @Parameter(description = "de or en") @RequestParam(required = false) String language) {
        Locale locale = ExportResponses.locale(language);
        List<Row> rows = service.overview(propertyId, status);
        ExportTable.Builder table = ExportTable.builder(text("export.list.DEPOSITS", locale))
                .filter(text("export.filter.date", locale) + ": " + service.today());
        if (status != null) {
            table.filter(text("export.filter.status", locale) + ": " + text("export.deposit." + status, locale));
        }
        table.column(text("export.col.property", locale), TEXT).column(text("export.col.lease", locale), TEXT)
                .column(text("export.col.units", locale), TEXT).column(text("export.col.tenants", locale), TEXT)
                .column(text("export.col.depositType", locale), TEXT)
                .column(text("export.col.agreed", locale), AMOUNT).column(text("export.col.received", locale), AMOUNT)
                .column(text("export.col.interest", locale), AMOUNT).column(text("export.col.balance", locale), AMOUNT)
                .column(text("export.col.status", locale), TEXT);
        for (Row r : rows) {
            table.row(r.deposit().propertyName(), r.deposit().leaseReference(), String.join(", ", r.unitNames()),
                    String.join(", ", r.tenantNames()), text("export.depositType." + r.deposit().type(), locale),
                    r.deposit().amount(), r.received(), r.interest(), r.balance(),
                    text("export.deposit." + r.status(), locale));
        }
        for (PropertyDepositSums s : sums(rows)) {
            table.row(s.propertyName() + " – " + text("export.total", locale), null, null, null, null, s.amount(),
                    s.received(), s.interest(), s.balance(), null);
        }
        ExportTable built = table.build();
        ExportResponses.requireRows(rows.size());
        exportLog.record("DEPOSITS", format, (propertyId == null ? "" : "propertyId=" + propertyId)
                + (status == null ? "" : " status=" + status), rows.size());
        return ExportResponses.file(built, format, locale, "deposits", service.today());
    }

    private String text(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    // Account of one deposit

    record DepositInterestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record DepositOpenItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long chargeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) ChargeType type,
            String rentComponentType,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal open) {

        static DepositOpenItemResponse of(OpenCharge c) {
            return new DepositOpenItemResponse(c.chargeId(), c.type(),
                    c.rentComponentType() == null ? null : c.rentComponentType().name(), c.dueDate(), c.open());
        }
    }

    record DepositDeductionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DepositDeductionKind kind,
            Long chargeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reason,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Offset from the deposit when finalized")
            BigDecimal offset,
            Long handoverProtocolId,
            Long ticketId) {

        @Override
        public String toString() {
            return "DepositDeductionResponse[kind=" + kind + ", redacted]";
        }
    }

    enum DepositDeductionKind {
        OPEN_ITEM,
        OTHER
    }

    record DepositSettlementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DepositDeductionResponse> deductions,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal deductionTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal offset,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal retention,
            String retentionReason,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal payout,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Deductions above the balance, still open")
            BigDecimal remainingClaim,
            String payoutIban,
            LocalDate guaranteeReturnedDate,
            BigDecimal guaranteeClaimAmount,
            Long letterDocumentId,
            OffsetDateTime finalizedAt,
            BigDecimal releaseOffset,
            BigDecimal releasePayout,
            Long releaseLetterDocumentId,
            OffsetDateTime releasedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        @Override
        public String toString() {
            return "DepositSettlementResponse[status=" + status + ", redacted]";
        }
    }

    record DepositAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int instalments,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal received,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interest,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DepositInterestResponse> interestEntries,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean settlementPossible,
            DepositSettlementResponse settlement,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DepositOpenItemResponse> openItems,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenantIbans) {

        static DepositAccountResponse of(Account a) {
            return of(a, true);
        }

        static DepositAccountResponse of(Account a, boolean withIbans) {
            DepositSettlementResponse settlement = null;
            if (a.settlement() != null) {
                var s = a.settlement();
                var c = a.calculation();
                List<DepositDeductionResponse> deductions = new ArrayList<>();
                for (int i = 0; i < s.deductions().size(); i++) {
                    Deduction d = s.deductions().get(i);
                    deductions.add(new DepositDeductionResponse(DepositDeductionKind.valueOf(d.kind()), d.chargeId(), d.reason(),
                            d.amount(), c.offsets().get(i), d.handoverProtocolId(), d.ticketId()));
                }
                boolean draft = "DRAFT".equals(s.status());
                settlement = new DepositSettlementResponse(s.status(), deductions, c.deductions(),
                        draft ? c.offset() : s.offsetAmount(), draft ? c.retention() : s.retentionAmount(),
                        s.retentionReason(), draft ? c.payout() : s.payoutAmount(), c.remainingClaim(),
                        Iban.shown(s.payoutIban(), withIbans), s.guaranteeReturnedDate(), s.guaranteeClaimAmount(), s.letterDocumentId(),
                        s.finalizedAt(), s.releaseOffsetAmount(), s.releasePayoutAmount(),
                        s.releaseLetterDocumentId(), s.releasedAt(), s.version());
            }
            return new DepositAccountResponse(a.deposit().leaseId(), a.deposit().type(), a.deposit().amount(),
                    a.deposit().instalments(), a.received(), a.interest(), a.balance(), a.status(),
                    a.interestEntries().stream().map(i -> new DepositInterestResponse(i.id(), i.date(), i.amount(),
                            i.version())).toList(),
                    a.settlementPossible(), settlement, a.openItems().stream().map(DepositOpenItemResponse::of).toList(),
                    a.tenantIbans().stream().map(i -> Iban.shown(i, withIbans)).toList());
        }

        @Override
        public String toString() {
            return "DepositAccountResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    @GetMapping(LEASE_DEPOSIT + "/account")
    @Operation(operationId = "getDepositAccount",
            summary = "Received amount, interest, balance, status and settlement of the deposit of a lease")
    DepositAccountResponse account(@PathVariable long leaseId, UserAuthentication authentication) {
        return DepositAccountResponse.of(service.account(leaseId), authentication.user().seesIbans());
    }

    record DepositInterestRequest(@NotNull LocalDate date,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount) {
    }

    @PostMapping(LEASE_DEPOSIT + "/interest")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE + " or " + Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "addDepositInterest", summary = "Records interest credited to the deposit account")
    DepositAccountResponse addInterest(@PathVariable long leaseId, @Valid @RequestBody DepositInterestRequest request) {
        service.addInterest(leaseId, request.date(), request.amount());
        return DepositAccountResponse.of(service.account(leaseId));
    }

    @DeleteMapping(LEASE_DEPOSIT + "/interest/{interestId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE + " or " + Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteDepositInterest", summary = "Deletes an interest entry")
    DepositAccountResponse deleteInterest(@PathVariable long leaseId, @PathVariable long interestId,
            @RequestParam int version) {
        service.deleteInterest(leaseId, interestId, version);
        return DepositAccountResponse.of(service.account(leaseId));
    }

    // Settlement

    record DepositDeductionRequest(@NotNull DepositDeductionKind kind,
            @Schema(description = "OPEN_ITEM: the charge") Long chargeId,
            @NotBlank @Size(max = 500) String reason,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            Long handoverProtocolId,
            Long ticketId) {

        @Override
        public String toString() {
            return "DepositDeductionRequest[kind=" + kind + ", redacted]";
        }
    }

    record DepositSettlementRequest(
            @NotNull List<@Valid @NotNull DepositDeductionRequest> deductions,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal retention,
            @Size(max = 500) String retentionReason,
            @ValidIban String payoutIban,
            @Schema(description = "Guarantees and sureties: the document was returned on") LocalDate
                    guaranteeReturnedDate,
            @Schema(description = "Guarantees and sureties: claim made against the guarantor") @DecimalMin("0.01")
            @Digits(integer = 10, fraction = 2) BigDecimal guaranteeClaimAmount,
            @Schema(description = "Required to change a saved draft") Integer version) {

        @Override
        public String toString() {
            return "DepositSettlementRequest[redacted]";
        }
    }

    @PutMapping(LEASE_DEPOSIT + "/settlement")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "saveDepositSettlement", summary = "Saves the draft of the deposit settlement")
    DepositAccountResponse saveSettlement(@PathVariable long leaseId, @Valid @RequestBody DepositSettlementRequest request) {
        List<Deduction> deductions = request.deductions().stream()
                .map(d -> new Deduction(d.kind().name(), d.kind() == DepositDeductionKind.OPEN_ITEM ? d.chargeId() : null,
                        d.reason().strip(), d.amount(), d.handoverProtocolId(), d.ticketId()))
                .toList();
        return DepositAccountResponse.of(service.saveDraft(leaseId, new SettlementInput(deductions,
                request.retention(), request.retentionReason(),
                Iban.normalize(request.payoutIban()),
                request.guaranteeReturnedDate(), request.guaranteeClaimAmount(), request.version())));
    }

    @DeleteMapping(LEASE_DEPOSIT + "/settlement")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteDepositSettlement", summary = "Discards the draft of the deposit settlement")
    ResponseEntity<Void> deleteSettlement(@PathVariable long leaseId, @RequestParam int version) {
        service.deleteDraft(leaseId, version);
        return ResponseEntity.noContent().build();
    }

    record DepositVersionRequest(@NotNull Integer version) {
    }

    @PostMapping(LEASE_DEPOSIT + "/settlement/finalize")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "finalizeDepositSettlement",
            summary = "Finalizes the settlement: offsets the deductions from the deposit and writes the letter")
    DepositAccountResponse finalizeSettlement(@PathVariable long leaseId,
            @Valid @RequestBody DepositVersionRequest request) {
        return DepositAccountResponse.of(service.finalizeSettlement(leaseId, request.version()));
    }

    @PostMapping(LEASE_DEPOSIT + "/settlement/release")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "releaseDepositRetention",
            summary = "Releases the retention: offsets open back payments, pays out the rest, writes the letter")
    DepositAccountResponse release(@PathVariable long leaseId, @Valid @RequestBody DepositVersionRequest request) {
        return DepositAccountResponse.of(service.release(leaseId, request.version()));
    }
}
