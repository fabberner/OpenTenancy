package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.opentenancy.condominium.CommunityStatementCalculator.LineResult;
import org.opentenancy.condominium.CommunityStatementCalculator.UnitLine;
import org.opentenancy.condominium.CommunityStatementRepository.BankAccount;
import org.opentenancy.condominium.CommunityStatementRepository.FormerOwner;
import org.opentenancy.condominium.CommunityStatementRepository.Statement;
import org.opentenancy.condominium.CommunityStatementRepository.Status;
import org.opentenancy.condominium.CommunityStatementRepository.UnitStatement;
import org.opentenancy.condominium.CommunityStatementService.Details;
import org.opentenancy.condominium.CommunityStatementService.Finalization;
import org.opentenancy.condominium.StatementResult.AssetReport;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * WEG annual statement and asset report (requirement 030): every role reads; CONDOMINIUM_WRITE assigns bank
 * accounts, prepares and calculates; ACCOUNTING_APPROVE finalizes after the owners' resolution.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Community statements")
class CommunityStatementController {

    private final CommunityStatementService service;

    CommunityStatementController(CommunityStatementService service) {
        this.service = service;
    }

    // Bank accounts

    record CommunityBankAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long bankAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String iban,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openingBalance,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate openingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static CommunityBankAccountResponse of(BankAccount a) {
            return new CommunityBankAccountResponse(a.id(), a.bankAccountId(), a.name(), a.iban(), a.openingBalance(),
                    a.openingDate(), a.version());
        }
    }

    record CommunityBankAccountRequest(@NotNull Long bankAccountId,
            @NotNull @Digits(integer = 10, fraction = 2) BigDecimal openingBalance,
            @Schema(description = "Balance at the end of the previous day") @NotNull LocalDate openingDate) {
    }

    @GetMapping("/communities/{id}/bank-accounts")
    @Operation(operationId = "listCommunityBankAccounts", summary = "Bank accounts of the community")
    List<CommunityBankAccountResponse> bankAccounts(@PathVariable long id) {
        return service.bankAccounts(id).stream().map(CommunityBankAccountResponse::of).toList();
    }

    @PostMapping("/communities/{id}/bank-accounts")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "addCommunityBankAccount", summary = "Assign a managed bank account to the community")
    List<CommunityBankAccountResponse> addBankAccount(@PathVariable long id,
            @Valid @RequestBody CommunityBankAccountRequest request) {
        return service.addBankAccount(id, request.bankAccountId(), request.openingBalance(), request.openingDate())
                .stream().map(CommunityBankAccountResponse::of).toList();
    }

    @DeleteMapping("/communities/{id}/bank-accounts/{accountId}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "removeCommunityBankAccount", summary = "Remove a bank account from the community")
    ResponseEntity<Void> removeBankAccount(@PathVariable long id, @PathVariable long accountId,
            @RequestParam int version) {
        service.removeBankAccount(id, accountId, version);
        return ResponseEntity.noContent().build();
    }

    // Statements

    record CommunityStatementSummary(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long communityId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean correction,
            OffsetDateTime calculatedAt,
            BigDecimal allocatedTotal,
            BigDecimal settlement,
            LocalDate resolutionDate,
            OffsetDateTime finalizedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static CommunityStatementSummary of(Statement s) {
            return new CommunityStatementSummary(s.id(), s.communityId(), s.year(), s.status(),
                    s.correctsId() != null, s.calculatedAt(),
                    s.result() == null ? null : s.result().allocatedTotal(),
                    s.result() == null ? null : s.result().settlement(), s.resolutionDate(), s.finalizedAt(),
                    s.version());
        }
    }

    record CommunityStatementLineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String id,
            @Schema(requiredMode = RequiredMode.REQUIRED) CommunityStatementCalculator.LineKind kind,
            Long costTypeId,
            Long reserveId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal apportionable,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CommunityStatementCalculator.StatementKey> keys,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalBasis,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean undistributed) {

        static CommunityStatementLineResponse of(LineResult l) {
            return new CommunityStatementLineResponse(l.id(), l.kind(), l.costTypeId(), l.reserveId(), l.label(),
                    l.amount(), l.apportionable(), l.laborCost(), l.keys(), l.totalBasis(), l.undistributed());
        }
    }

    @Schema(description = "A check of the statement; errors prevent finalizing")
    record CommunityStatementCheck(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean error,
            Long unitId,
            Long costTypeId,
            BigDecimal amount) {
    }

    record CommunityExpense(
            long costTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int bills) {
    }

    record ReserveWithdrawal(
            long reserveId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reserveName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate paidDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {
    }

    record ReserveBalance(
            long reserveId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal opening,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal contributions,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal withdrawals,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal closing) {
    }

    record BankBalance(
            @Schema(requiredMode = RequiredMode.REQUIRED) long bankAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String iban,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal opening,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal receipts,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal payments,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal closing) {
    }

    record OpenClaim(
            long unitAccountId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, BigDecimal> open,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal total) {
    }

    record OpenLiability(
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            String vendorName,
            String invoiceNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate invoiceDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {
    }

    @Schema(description = "Vermögensbericht (§ 28 (4) WEG)")
    record AssetReportResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ReserveBalance> reserves,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<BankBalance> bank,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal bankTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OpenClaim> claims,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal claimsTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OpenLiability> liabilities,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal liabilitiesTotal) {

        static AssetReportResponse of(AssetReport a) {
            return new AssetReportResponse(
                    a.reserves().stream().map(r -> new ReserveBalance(r.reserveId(), r.name(), r.opening(),
                            r.contributions(), r.withdrawals(), r.closing())).toList(),
                    a.bank().stream().map(b -> new BankBalance(b.bankAccountId(), b.name(), b.iban(), b.opening(),
                            b.receipts(), b.payments(), b.closing())).toList(),
                    a.bankTotal(),
                    a.claims().stream().map(c -> new OpenClaim(c.unitAccountId(), c.reference(), c.unitName(),
                            c.open(), c.total())).toList(),
                    a.claimsTotal(),
                    a.liabilities().stream().map(l -> new OpenLiability(l.costTypeName(), l.vendorName(),
                            l.invoiceNumber(), l.invoiceDate(), l.amount())).toList(),
                    a.liabilitiesTotal());
        }
    }

    record UnitStatementLineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String lineId,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal basis,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalBasis,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal apportionable,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost) {

        static UnitStatementLineResponse of(UnitLine l) {
            return new UnitStatementLineResponse(l.lineId(), l.basis(), l.totalBasis(), l.amount(), l.apportionable(),
                    l.laborCost());
        }
    }

    record FormerOwnerResponse(
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> owners,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal advancesDue,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal advancesPaid) {

        static FormerOwnerResponse of(FormerOwner f) {
            return new FormerOwnerResponse(f.reference(), f.owners(), f.advancesDue(), f.advancesPaid());
        }
    }

    record UnitStatementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            Long unitAccountId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal allocatedTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal advancesDue,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal advancesPaid,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Positive: additional payment, negative: credit") BigDecimal settlement,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal apportionable,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<UnitStatementLineResponse> lines,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<FormerOwnerResponse> formerOwners,
            Long settlementChargeId,
            Long documentId) {

        static UnitStatementResponse of(UnitStatement u) {
            return new UnitStatementResponse(u.id(), u.unitId(), u.unitName(), u.unitAccountId(), u.reference(),
                    u.allocatedTotal(), u.advancesDue(), u.advancesPaid(), u.settlement(), u.apportionable(),
                    u.laborCost(), u.lines().stream().map(UnitStatementLineResponse::of).toList(),
                    u.formerOwners().stream().map(FormerOwnerResponse::of).toList(), u.settlementChargeId(),
                    u.documentId());
        }
    }

    record CommunityStatementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) CommunityStatementSummary statement,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String communityName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean propertyArchived,
            String resolutionReference,
            LocalDate settlementDueDate,
            Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CommunityStatementLineResponse> lines,
            BigDecimal advancesDue,
            BigDecimal advancesPaid,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CommunityExpense> expenses,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ReserveWithdrawal> withdrawals,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CommunityStatementCheck> checks,
            AssetReportResponse assets,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<UnitStatementResponse> units) {

        static CommunityStatementResponse of(Details d) {
            Statement s = d.statement();
            StatementResult r = s.result();
            return new CommunityStatementResponse(CommunityStatementSummary.of(s), d.community().propertyId(),
                    d.community().name(), d.community().propertyArchived(), s.resolutionReference(),
                    s.settlementDueDate(), s.documentId(),
                    r == null ? List.of() : r.lines().stream().map(CommunityStatementLineResponse::of).toList(),
                    r == null ? null : r.advancesDue(), r == null ? null : r.advancesPaid(),
                    r == null ? List.of() : r.expenses().stream().map(e -> new CommunityExpense(e.costTypeId(),
                            e.costTypeName(), e.amount(), e.bills())).toList(),
                    r == null ? List.of() : r.withdrawals().stream().map(w -> new ReserveWithdrawal(w.reserveId(),
                            w.reserveName(), w.costTypeName(), w.paidDate(), w.amount())).toList(),
                    r == null ? List.of() : r.warnings().stream().map(w -> new CommunityStatementCheck(w.code(),
                            w.error(), w.unitId(), w.costTypeId(), w.amount())).toList(),
                    r == null ? null : AssetReportResponse.of(r.assets()),
                    d.units().stream().map(UnitStatementResponse::of).toList());
        }
    }

    record CommunityStatementRequest(@NotNull @Min(2000) @Max(2200) Integer year) {
    }

    record CommunityStatementVersion(@NotNull Integer version) {
    }

    record CommunityStatementFinalization(@NotNull LocalDate resolutionDate,
            @Size(max = 100) String resolutionReference,
            @Schema(description = "Default: 30 days after the resolution") LocalDate settlementDueDate,
            @NotNull Integer version) {
    }

    @GetMapping("/communities/{id}/statements")
    @Operation(operationId = "listCommunityStatements", summary = "Annual statements of the community")
    List<CommunityStatementSummary> list(@PathVariable long id) {
        return service.list(id).stream().map(CommunityStatementSummary::of).toList();
    }

    @PostMapping("/communities/{id}/statements")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createCommunityStatement",
            summary = "Prepare and calculate the annual statement of a year (a correction if one is final)")
    ResponseEntity<CommunityStatementResponse> create(@PathVariable long id,
            @Valid @RequestBody CommunityStatementRequest request) {
        CommunityStatementResponse created = CommunityStatementResponse.of(service.create(id, request.year()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/community-statements/"
                + created.statement().id())).body(created);
    }

    @GetMapping("/community-statements/{id}")
    @Operation(operationId = "getCommunityStatement", summary = "Annual statement with units and asset report")
    CommunityStatementResponse get(@PathVariable long id) {
        return CommunityStatementResponse.of(service.get(id));
    }

    @PostMapping("/community-statements/{id}/calculation")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "calculateCommunityStatement", summary = "Calculate the draft again")
    CommunityStatementResponse calculate(@PathVariable long id,
            @Valid @RequestBody CommunityStatementVersion request) {
        return CommunityStatementResponse.of(service.calculate(id, request.version()));
    }

    @DeleteMapping("/community-statements/{id}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "deleteCommunityStatement", summary = "Delete a draft")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/community-statements/{id}/finalization")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "finalizeCommunityStatement",
            summary = "After the resolution: charge the settlements, store the statements, lock")
    CommunityStatementResponse finalizeStatement(@PathVariable long id,
            @Valid @RequestBody CommunityStatementFinalization request) {
        String reference = request.resolutionReference() == null || request.resolutionReference().isBlank() ? null
                : request.resolutionReference().trim();
        return CommunityStatementResponse.of(service.finalizeStatement(id, new Finalization(request.resolutionDate(),
                reference, request.settlementDueDate(), request.version())));
    }

    @GetMapping(path = "/community-statements/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadCommunityStatement", summary = "Total statement with asset report as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> totalPdf(@PathVariable long id) {
        return pdf(service.totalPdf(id), service.totalFileName(id));
    }

    @GetMapping(path = "/unit-statements/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadUnitStatement", summary = "Individual statement of a unit as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> unitPdf(@PathVariable long id) {
        return pdf(service.unitPdf(id), service.unitFileName(id));
    }

    private static ResponseEntity<byte[]> pdf(byte[] content, String fileName) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(content);
    }
}
