package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.opentenancy.accounting.PaymentRepository.Filter;
import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Payments and their allocation to leases and charges (requirement 008). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Payments")
class PaymentController {

    private final PaymentService service;
    private final PaymentSplitService splits;
    private final LeaseBillingQuery leases;

    PaymentController(PaymentService service, PaymentSplitService splits, LeaseBillingQuery leases) {
        this.service = service;
        this.splits = splits;
        this.leases = leases;
    }

    /** A part of a split payment: its debtor and amount (requirement 214). Names are personal data. */
    record SplitPartResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long paymentId,
            Long leaseId,
            Long unitAccountId,
            @Schema(description = "Reference of the lease or unit account") String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tenants of the lease") List<String> names,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {

        @Override
        public String toString() {
            return "SplitPartResponse[paymentId=" + paymentId + ", redacted]";
        }
    }

    /** What the response shows about a split: the parts of an original, the amount of a part's original. */
    private record SplitInfo(BigDecimal originalAmount, List<SplitPartResponse> parts) {

        static final SplitInfo NONE = new SplitInfo(null, null);
    }

    record PaymentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long bankAccountId,
            String bankAccountName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bookingDate,
            LocalDate valueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) PaymentDirection direction,
            String counterpartyName,
            String counterpartyIban,
            String purpose,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "BANK_IMPORT, MANUAL, DEPOSIT, DIRECT_DEBIT or SPLIT (a part of a split payment)")
            String source,
            @Schema(requiredMode = RequiredMode.REQUIRED) PaymentStatus status,
            Long leaseId,
            String leaseReference,
            @Schema(description = "Tenants of the assigned lease") List<String> tenantNames,
            @Schema(description = "The WEG unit account the payment is assigned to (ADR-020)") Long unitAccountId,
            @Schema(description = "W-000001") String unitAccountReference,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Allocated to charges") BigDecimal allocated,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Credit of the lease from this payment")
            BigDecimal credit,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            @Schema(description = "A part of a split payment: the original (requirement 214)") Long splitFromPaymentId,
            @Schema(description = "A part of a split payment: the amount of the original") BigDecimal splitFromAmount,
            @Schema(description = "A split payment (status SPLIT): its parts") List<SplitPartResponse> parts) {

        static PaymentResponse of(Payment p, LeasePayer lease, PaymentRepository.UnitAccountLabel account,
                SplitInfo split, boolean withIbans) {
            boolean assigned = p.leaseId() != null || p.unitAccountId() != null;
            return new PaymentResponse(p.id(), p.bankAccountId(), p.bankAccountName(), p.bookingDate(), p.valueDate(),
                    p.amount(), p.direction(), p.counterpartyName(), Iban.shown(p.counterpartyIban(), withIbans), p.purpose(), p.source(),
                    p.status(), p.leaseId(), lease == null ? null : lease.reference(),
                    lease == null ? null : lease.tenantNames(), p.unitAccountId(),
                    account == null ? null : account.reference(), p.allocated(),
                    assigned ? p.unallocated() : BigDecimal.ZERO, p.version(), p.splitFromPaymentId(),
                    split.originalAmount(), split.parts());
        }

        @Override
        public String toString() {
            return "PaymentResponse[id=" + id + ", redacted]";
        }
    }

    record SuggestionResponse(
            @Schema(description = "The lease; empty for a unit account") Long leaseId,
            @Schema(description = "The WEG unit account (ADR-020)") Long unitAccountId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenantNames,
            BigDecimal openAmount,
            BigDecimal monthlyRent,
            @Schema(requiredMode = RequiredMode.REQUIRED) PaymentMatcher.Reason reason) {

        @Override
        public String toString() {
            return "SuggestionResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    record AllocationRequest(
            @Schema(description = "Exactly one of leaseId and unitAccountId") Long leaseId,
            Long unitAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {

        Debtor debtor() {
            if ((leaseId == null) == (unitAccountId == null)) {
                throw new FieldValidationException("leaseId", "OneDebtor");
            }
            return leaseId != null ? Debtor.lease(leaseId) : Debtor.unitAccount(unitAccountId);
        }
    }

    record VersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record SplitPartRequest(
            @Schema(description = "Exactly one of leaseId and unitAccountId") Long leaseId,
            Long unitAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.01")
            @Digits(integer = 10, fraction = 2) BigDecimal amount) {

        PaymentSplitService.Part part() {
            if ((leaseId == null) == (unitAccountId == null)) {
                throw new FieldValidationException("parts", "OneDebtor");
            }
            return new PaymentSplitService.Part(leaseId != null ? Debtor.lease(leaseId)
                    : Debtor.unitAccount(unitAccountId), amount);
        }
    }

    record SplitRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "2-10 parts that add up to the amount")
            @NotNull List<@Valid @NotNull SplitPartRequest> parts) {
    }

    record ManualPaymentRequest(
            @NotNull LocalDate bookingDate,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Size(max = 1000) String purpose,
            @Schema(description = "The recorded account the money arrived on; empty: none, e.g. cash (requirement 115)")
            Long bankAccountId) {

        @Override
        public String toString() {
            return "ManualPaymentRequest[bookingDate=" + bookingDate + ", redacted]";
        }
    }

    @GetMapping("/payments")
    @Operation(operationId = "listPayments", summary = "Payments, searchable by sender, IBAN and purpose",
            description = "Sortable by bookingDate, amount, counterparty; from/to filter the booking date.")
    @Transactional(readOnly = true)
    PageResponse<PaymentResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) PaymentDirection direction,
            @RequestParam(required = false) Long bankAccountId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @Parameter(description = "Payments of the property: assigned to it, or open on an account for it")
            @RequestParam(required = false) Long propertyId, UserAuthentication authentication) {
        PageResponse<Payment> page = service.list(
                new Filter(status, direction, bankAccountId, null, null, from, to, propertyId), query);
        return withLeases(page, authentication.user().seesIbans());
    }

    @GetMapping("/leases/{leaseId}/payments")
    @Operation(operationId = "listLeasePayments", summary = "Payments assigned to the lease, newest first")
    @Transactional(readOnly = true)
    PageResponse<PaymentResponse> listByLease(@PathVariable long leaseId, @Valid @ParameterObject PageQuery query,
            UserAuthentication authentication) {
        if (!leases.exists(leaseId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return withLeases(service.list(new Filter(null, null, null, leaseId), query),
                authentication.user().seesIbans());
    }

    @GetMapping("/payments/{id}/suggestions")
    @Operation(operationId = "listPaymentSuggestions", summary = "Leases the payment probably belongs to")
    @Transactional(readOnly = true)
    List<SuggestionResponse> suggestions(@PathVariable long id) {
        return service.suggestions(id).stream().map(s -> {
            PaymentMatcher.LeaseCandidate c = s.lease();
            if (c.unitAccount()) {
                PaymentRepository.UnitAccountLabel label = service.unitAccountLabels(List.of(c.leaseId()))
                        .get(c.leaseId());
                return new SuggestionResponse(null, c.leaseId(), c.reference(), label.propertyName(),
                        List.of(label.unitName()), c.tenantNames(), c.openAmount(), c.monthlyRent(), s.reason());
            }
            LeasePayer payer = leases.payers(List.of(c.leaseId())).get(c.leaseId());
            return new SuggestionResponse(c.leaseId(), null, c.reference(), payer.propertyName(), payer.unitNames(),
                    c.tenantNames(), c.openAmount(), c.monthlyRent(), s.reason());
        }).toList();
    }

    @PostMapping("/payments/{id}/allocation")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "allocatePayment",
            summary = "Assign the payment to a lease and allocate it to the open charges by the legal order")
    PaymentResponse allocate(@PathVariable long id, @Valid @RequestBody AllocationRequest request) {
        return response(service.allocate(id, request.version(), request.debtor()));
    }

    @DeleteMapping("/payments/{id}/allocation")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "undoPaymentAllocation", summary = "Undo the allocation of an imported payment")
    PaymentResponse undo(@PathVariable long id, @RequestParam int version) {
        return response(service.undo(id, version));
    }

    @PostMapping("/payments/{id}/split")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "splitPayment", summary = "Split an open incoming payment across several leases or "
            + "unit accounts and allocate each part (requirement 214)")
    PaymentResponse split(@PathVariable long id, @Valid @RequestBody SplitRequest request) {
        return response(splits.split(id, request.version(),
                request.parts().stream().map(SplitPartRequest::part).toList()));
    }

    @DeleteMapping("/payments/{id}/split")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "undoPaymentSplit",
            summary = "Undo a split: remove the parts with their allocations, the payment is open again")
    PaymentResponse undoSplit(@PathVariable long id, @RequestParam int version) {
        return response(splits.undo(id, version));
    }

    @PostMapping("/payments/{id}/ignore")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "ignorePayment", summary = "Mark an open payment as not rent-related")
    PaymentResponse ignore(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.ignore(id, request.version(), true));
    }

    @DeleteMapping("/payments/{id}/ignore")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "unignorePayment", summary = "Take back the mark \"not rent-related\"")
    PaymentResponse unignore(@PathVariable long id, @RequestParam int version) {
        return response(service.ignore(id, version, false));
    }

    @PostMapping("/leases/{leaseId}/payments")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "recordPayment", summary = "Record a payment by hand, e.g. cash")
    ResponseEntity<PaymentResponse> record(@PathVariable long leaseId,
            @Valid @RequestBody ManualPaymentRequest request) {
        PaymentResponse created = response(service.recordManual(Debtor.lease(leaseId), request.bookingDate(),
                request.amount(),
                request.purpose() == null || request.purpose().isBlank() ? null : request.purpose().strip(),
                request.bankAccountId()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/payments/" + created.id())).body(created);
    }

    @DeleteMapping("/payments/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deletePayment", summary = "Delete a manual payment")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.deleteManual(id, version);
        return ResponseEntity.noContent().build();
    }

    private PaymentResponse response(Payment payment) {
        return withLeases(new PageResponse<>(List.of(payment), 0, 1, 1), true).items().getFirst();
    }

    private PageResponse<PaymentResponse> withLeases(PageResponse<Payment> page, boolean withIbans) {
        Map<Long, List<Payment>> parts = service.parts(page.items().stream()
                .filter(p -> p.status() == PaymentStatus.SPLIT).map(Payment::id).toList());
        Map<Long, BigDecimal> originals = service.amounts(page.items().stream().map(Payment::splitFromPaymentId)
                .filter(Objects::nonNull).distinct().toList());
        List<Payment> all = new ArrayList<>(page.items());
        parts.values().forEach(all::addAll);
        List<Long> ids = all.stream().map(Payment::leaseId).filter(Objects::nonNull).distinct().toList();
        Map<Long, LeasePayer> payers = ids.isEmpty() ? Map.of() : leases.payers(ids);
        List<Long> accountIds = all.stream().map(Payment::unitAccountId).filter(Objects::nonNull)
                .distinct().toList();
        Map<Long, PaymentRepository.UnitAccountLabel> accounts = accountIds.isEmpty() ? Map.of()
                : service.unitAccountLabels(accountIds);
        return page.map(p -> {
            SplitInfo split = SplitInfo.NONE;
            if (p.status() == PaymentStatus.SPLIT) {
                split = new SplitInfo(null, parts.getOrDefault(p.id(), List.of()).stream()
                        .map(part -> part(part, payers, accounts)).toList());
            } else if (p.splitFromPaymentId() != null) {
                split = new SplitInfo(originals.get(p.splitFromPaymentId()), null);
            }
            return PaymentResponse.of(p, p.leaseId() == null ? null : payers.get(p.leaseId()),
                    p.unitAccountId() == null ? null : accounts.get(p.unitAccountId()), split, withIbans);
        });
    }

    private static SplitPartResponse part(Payment part, Map<Long, LeasePayer> payers,
            Map<Long, PaymentRepository.UnitAccountLabel> accounts) {
        LeasePayer lease = part.leaseId() == null ? null : payers.get(part.leaseId());
        PaymentRepository.UnitAccountLabel account = part.unitAccountId() == null ? null
                : accounts.get(part.unitAccountId());
        String reference = lease != null ? lease.reference() : account != null ? account.reference() : null;
        List<String> names = lease != null ? lease.tenantNames() : List.of();
        return new SplitPartResponse(part.id(), part.leaseId(), part.unitAccountId(), reference, names,
                part.amount());
    }
}
