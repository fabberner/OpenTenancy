package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.OwnerPayoutRepository.Candidate;
import org.opentenancy.accounting.OwnerPayoutRepository.Fee;
import org.opentenancy.accounting.OwnerPayoutRepository.Payout;
import org.opentenancy.accounting.OwnerStatementCalculator.Kind;
import org.opentenancy.accounting.OwnerStatementRepository.LineView;
import org.opentenancy.accounting.OwnerStatementRepository.ShareView;
import org.opentenancy.accounting.OwnerStatementRepository.Statement;
import org.opentenancy.accounting.OwnerStatementRepository.Status;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * Owner statements, payouts to owners and management fees (requirement 023). Statements are prepared like utility
 * statements and finalized and sent by approving roles (requirement 022).
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Owner statements")
class OwnerStatementController {

    private final OwnerStatementService service;

    OwnerStatementController(OwnerStatementService service) {
        this.service = service;
    }

    record WarningResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> params) {
    }

    record OwnerStatementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<WarningResponse> warnings,
            Instant calculatedAt,
            Instant finalizedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static OwnerStatementResponse of(Statement s) {
            return new OwnerStatementResponse(s.id(), s.propertyId(), s.propertyName(), s.periodFrom(), s.periodTo(),
                    s.status(), s.warnings().stream().map(w -> new WarningResponse(w.code(), w.params())).toList(),
                    s.calculatedAt(), s.finalizedAt(), s.version());
        }
    }

    record ShareResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long ownerContactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ownerName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openingBalance,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal income,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal expenses,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal managementFee,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal managementFeeVat,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal corrections,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal payouts,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Positive: owed to the owner")
            BigDecimal closingBalance,
            Long documentId,
            LocalDate sentDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ShareResponse of(ShareView s) {
            return new ShareResponse(s.id(), s.ownerId(), s.ownerName(), s.openingBalance(), s.income(),
                    s.expenses(), s.managementFee(), s.managementFeeVat(), s.corrections(), s.payouts(),
                    s.closingBalance(), s.documentId(), s.sentDate(), s.version());
        }

        @Override
        public String toString() {
            return "ShareResponse[id=" + id + ", redacted]";
        }
    }

    record LineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
            @Schema(description = "INCOME: charge category; FEE: unit type; CORRECTION: PAYMENT, BILL or PAYOUT")
            String category,
            Long leaseId,
            String leaseReference,
            Long billId,
            String invoiceNumber,
            String vendorName,
            String costTypeName,
            Long paymentId,
            String counterpartyName,
            @Schema(description = "FEE: units × months") Integer unitCount,
            LocalDate itemDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareDenominator,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal total,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal share) {

        static LineResponse of(LineView l) {
            return new LineResponse(l.id(), l.kind(), l.category(), l.leaseId(), l.leaseReference(), l.billId(),
                    l.invoiceNumber(), l.vendorName(), l.costTypeName(), l.paymentId(), l.counterpartyName(),
                    l.unitCount(), l.itemDate(), l.shareNumerator(), l.shareDenominator(), l.total(), l.share());
        }

        @Override
        public String toString() {
            return "LineResponse[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    record OwnerStatementRequest(
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Long propertyId,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED, description = "First day of a month")
            LocalDate periodFrom,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED, description = "Last day of a month")
            LocalDate periodTo) {
    }

    record VersionRequest(@NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Integer version) {
    }

    record SendingRequest(
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate sentDate,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Integer version) {
    }

    @GetMapping("/owner-statements")
    @Operation(operationId = "listOwnerStatements", summary = "Owner statements, newest period first")
    List<OwnerStatementResponse> list(@RequestParam(required = false) Long propertyId) {
        return service.list(propertyId).stream().map(OwnerStatementResponse::of).toList();
    }

    @PostMapping("/owner-statements")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "createOwnerStatement", summary = "Create and calculate an owner statement")
    ResponseEntity<OwnerStatementResponse> create(@Valid @RequestBody OwnerStatementRequest request) {
        OwnerStatementResponse created = OwnerStatementResponse.of(service.create(request.propertyId(),
                request.periodFrom(), request.periodTo()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/owner-statements/" + created.id())).body(created);
    }

    @GetMapping("/owner-statements/{id}")
    @Operation(operationId = "getOwnerStatement", summary = "One owner statement")
    OwnerStatementResponse get(@PathVariable long id) {
        return OwnerStatementResponse.of(service.get(id));
    }

    @PostMapping("/owner-statements/{id}/calculation")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "calculateOwnerStatement", summary = "Calculate a draft again")
    OwnerStatementResponse calculate(@PathVariable long id) {
        return OwnerStatementResponse.of(service.calculate(id));
    }

    @PostMapping("/owner-statements/{id}/finalization")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "finalizeOwnerStatement", summary = "Fix the figures; the balance carries forward")
    OwnerStatementResponse finalizeStatement(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return OwnerStatementResponse.of(service.finalizeStatement(id, request.version()));
    }

    @DeleteMapping("/owner-statements/{id}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "deleteOwnerStatement", summary = "Delete a draft")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/owner-statements/{id}/shares")
    @Operation(operationId = "listOwnerStatementShares", summary = "The owners' shares with their balances")
    List<ShareResponse> shares(@PathVariable long id) {
        return service.shares(id).stream().map(ShareResponse::of).toList();
    }

    @GetMapping("/owner-statements/{id}/shares/{shareId}/lines")
    @Operation(operationId = "listOwnerStatementLines", summary = "The lines of an owner's share")
    List<LineResponse> lines(@PathVariable long id, @PathVariable long shareId) {
        return service.lines(id, shareId).stream().map(LineResponse::of).toList();
    }

    @GetMapping(path = "/owner-statements/{id}/shares/{shareId}/letter", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadOwnerStatementLetter",
            summary = "The letter with owner report (written and stored with the owner if missing)",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letter(@PathVariable long id, @PathVariable long shareId) {
        return pdf(service.letter(id, shareId), "Eigentuemerabrechnung.pdf");
    }

    @GetMapping(path = "/owner-statements/{id}/letters", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadOwnerStatementLetters", summary = "All letters as one PDF for printing",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letters(@PathVariable long id) {
        return pdf(service.letters(id), "Eigentuemerabrechnungen.pdf");
    }

    @PostMapping("/owner-statements/{id}/shares/{shareId}/email")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "emailOwnerStatement", summary = "Email the letter to the owner")
    ShareResponse email(@PathVariable long id, @PathVariable long shareId) {
        return ShareResponse.of(service.email(id, shareId));
    }

    @PostMapping("/owner-statements/{id}/shares/{shareId}/sending")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "recordOwnerStatementSending", summary = "Record that the letter was sent by post")
    ShareResponse send(@PathVariable long id, @PathVariable long shareId,
            @Valid @RequestBody SendingRequest request) {
        return ShareResponse.of(service.recordSending(id, shareId, request.version(), request.sentDate()));
    }

    // Payouts

    record PayoutResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long paymentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bookingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String counterpartyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long ownerContactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ownerName) {

        static PayoutResponse of(Payout p) {
            return new PayoutResponse(p.id(), p.paymentId(), p.bookingDate(), p.amount(), p.counterpartyName(),
                    p.ownerContactId(), p.ownerName());
        }

        @Override
        public String toString() {
            return "PayoutResponse[id=" + id + ", redacted]";
        }
    }

    record PayoutCandidateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long paymentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bookingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String counterpartyName,
            String purpose,
            @Schema(description = "Owner whose bank account received the payment") Long suggestedOwnerId) {

        static PayoutCandidateResponse of(Candidate c) {
            return new PayoutCandidateResponse(c.paymentId(), c.bookingDate(), c.amount(), c.counterpartyName(),
                    c.purpose(), c.suggestedOwnerId());
        }

        @Override
        public String toString() {
            return "PayoutCandidateResponse[paymentId=" + paymentId + ", redacted]";
        }
    }

    record PayoutRequest(
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Long paymentId,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Long ownerContactId) {
    }

    @GetMapping("/properties/{propertyId}/owner-payouts")
    @Operation(operationId = "listOwnerPayouts", summary = "Payouts to the owners of the property")
    List<PayoutResponse> payouts(@PathVariable long propertyId) {
        return service.payouts(propertyId).stream().map(PayoutResponse::of).toList();
    }

    @GetMapping("/properties/{propertyId}/owner-payout-candidates")
    @Operation(operationId = "listOwnerPayoutCandidates",
            summary = "Open outgoing payments, with the owner whose IBAN received them")
    List<PayoutCandidateResponse> payoutCandidates(@PathVariable long propertyId) {
        return service.payoutCandidates(propertyId).stream().map(PayoutCandidateResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/owner-payouts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createOwnerPayout", summary = "Link an open outgoing payment as payout to an owner")
    PayoutResponse linkPayout(@PathVariable long propertyId, @Valid @RequestBody PayoutRequest request) {
        return PayoutResponse.of(service.linkPayout(request.paymentId(), request.ownerContactId(), propertyId));
    }

    @DeleteMapping("/owner-payouts/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteOwnerPayout", summary = "Unlink a payout; the payment is open again")
    ResponseEntity<Void> unlinkPayout(@PathVariable long id) {
        service.unlinkPayout(id);
        return ResponseEntity.noContent().build();
    }

    // Management fees

    record FeeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitType,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthlyNetAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static FeeResponse of(Fee f) {
            return new FeeResponse(f.id(), f.unitType(), f.monthlyNetAmount(), f.validFrom(), f.version());
        }
    }

    record FeeRequest(
            @NotNull @Pattern(regexp = "APARTMENT|COMMERCIAL|PARKING_SPACE|GARAGE|CELLAR|OTHER")
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitType,
            @NotNull @DecimalMin("0") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2)
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthlyNetAmount,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED, description = "Start month (first day)")
            LocalDate validFrom) {
    }

    @GetMapping("/properties/{propertyId}/management-fees")
    @Operation(operationId = "listManagementFees", summary = "Management fees of the property by unit type")
    List<FeeResponse> fees(@PathVariable long propertyId) {
        return service.fees(propertyId).stream().map(FeeResponse::of).toList();
    }

    @PutMapping("/properties/{propertyId}/management-fees")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "saveManagementFee", summary = "Set the fee of a unit type from a month on")
    List<FeeResponse> saveFee(@PathVariable long propertyId, @Valid @RequestBody FeeRequest request) {
        return service.saveFee(propertyId, request.unitType(), request.monthlyNetAmount(), request.validFrom())
                .stream().map(FeeResponse::of).toList();
    }

    @DeleteMapping("/properties/{propertyId}/management-fees/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteManagementFee", summary = "Delete a fee")
    ResponseEntity<Void> deleteFee(@PathVariable long propertyId, @PathVariable long id,
            @RequestParam int version) {
        service.deleteFee(propertyId, id, version);
        return ResponseEntity.noContent().build();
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
