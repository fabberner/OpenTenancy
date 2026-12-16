package org.opentenancy.finance;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.finance.LoanPlan.EventType;
import org.opentenancy.finance.LoanPlan.Type;
import org.opentenancy.finance.LoanRepository.Loan;
import org.opentenancy.finance.LoanRepository.LoanData;
import org.opentenancy.finance.LoanRepository.PaymentCandidate;
import org.opentenancy.finance.LoanRepository.PropertyShare;
import org.opentenancy.finance.LoanRepository.Purpose;
import org.opentenancy.finance.LoanService.LoanDetails;
import org.opentenancy.finance.LoanService.Outlook;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RestController;

/** Loans (requirement 070): read with FINANCE_READ, changed with ACCOUNTING_WRITE (decision 236). */
@RestController
@RequestMapping(ApiPaths.BASE + "/loans")
@Tag(name = "Loans")
@PreAuthorize(Permissions.FINANCE_READ)
class LoanController {

    private final LoanService service;

    LoanController(LoanService service) {
        this.service = service;
    }

    record LoanPropertyRequest(@NotNull Long propertyId,
            @NotNull @DecimalMin("0.01") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal sharePercent) {
    }

    record LoanRequest(
            Long lenderContactId,
            @Schema(description = "Empty: the organization (private landlord)") Long ownerContactId,
            @Size(max = 100) String loanNumber,
            @NotNull Purpose purpose,
            @NotNull Type type,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal principal,
            @NotNull LocalDate payoutDate,
            @NotNull @DecimalMin("0.000") @DecimalMax("99.999") @Digits(integer = 2, fraction = 3)
            BigDecimal interestRate,
            LocalDate fixedUntil,
            @Schema(description = "Annuity: monthly instalment") @DecimalMin("0.01") @Digits(integer = 10, fraction = 2)
            BigDecimal instalment,
            @Schema(description = "Repayment loan: monthly repayment") @DecimalMin("0.01")
            @Digits(integer = 10, fraction = 2) BigDecimal repayment,
            @NotNull LocalDate firstInstalmentDate,
            @Schema(description = "Bullet loan: date of repayment") LocalDate endDate,
            @Size(max = 2000) String notes,
            @NotEmpty List<@Valid @NotNull LoanPropertyRequest> properties,
            @Schema(description = "Required for updates") Integer version) {

        LoanData data() {
            return new LoanData(lenderContactId, ownerContactId, blank(loanNumber), purpose, type, principal,
                    payoutDate, interestRate, fixedUntil, instalment, repayment, firstInstalmentDate, endDate,
                    blank(notes));
        }

        List<PropertyShare> shares() {
            return properties.stream().map(p -> new PropertyShare(p.propertyId(), null, p.sharePercent())).toList();
        }

        private static String blank(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }

        @Override
        public String toString() {
            return "LoanRequest[type=" + type + ", redacted]";
        }
    }

    record LoanPropertyResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal sharePercent) {
    }

    record LoanResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long lenderContactId, String lenderName, Long ownerContactId, String ownerName, String loanNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) Purpose purpose,
            @Schema(requiredMode = RequiredMode.REQUIRED) Type type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal principal,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate payoutDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interestRate,
            LocalDate fixedUntil, BigDecimal instalment, BigDecimal repayment,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate firstInstalmentDate,
            LocalDate endDate, String notes,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LoanPropertyResponse> properties,
            @Schema(description = "Remaining debt when the fixed interest ends; empty without fixed interest")
            BigDecimal debtAtFixedInterestEnd,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Annuity whose plan ends after 600 months with debt left") boolean neverRepaid,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static LoanResponse of(Loan l, Outlook outlook) {
            LoanData d = l.data();
            return new LoanResponse(l.id(), d.lenderContactId(), l.lenderName(), d.ownerContactId(), l.ownerName(),
                    d.loanNumber(), d.purpose(), d.type(), d.principal(), d.payoutDate(), d.interestRate(),
                    d.fixedUntil(), d.instalment(), d.repayment(), d.firstInstalmentDate(), d.endDate(), d.notes(),
                    l.properties().stream().map(p -> new LoanPropertyResponse(p.propertyId(), p.propertyName(),
                            p.sharePercent())).toList(), outlook.debtAtFixedInterestEnd(), outlook.neverRepaid(),
                    l.version());
        }
    }

    record LoanEventResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) EventType type,
            BigDecimal amount, BigDecimal interestRate, BigDecimal instalment,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record LoanPlanLineResponse(@Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interestRate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interest,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal repayment,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal specialRepayment,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal payment,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal remainingDebt,
            Long paymentId, LocalDate paymentDate,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Due more than 10 days ago and no bank payment assigned") boolean paymentMissing) {
    }

    record LoanYearResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal interest,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal repayment,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal debtAtYearEnd) {
    }

    record LoanDetailsResponse(@Schema(requiredMode = RequiredMode.REQUIRED) LoanResponse loan,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LoanEventResponse> events,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LoanPlanLineResponse> plan,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LoanYearResponse> years,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal currentDebt,
            @Schema(description = "Remaining debt when the fixed interest ends; empty without fixed interest")
            BigDecimal debtAtFixedInterestEnd,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Annuity whose plan ends after 600 months with debt left") boolean neverRepaid) {

        static LoanDetailsResponse of(LoanDetails d) {
            return new LoanDetailsResponse(LoanResponse.of(d.loan(), d.outlook()),
                    d.events().stream().map(e -> new LoanEventResponse(e.id(), e.date(), e.type(), e.amount(),
                            e.interestRate(), e.instalment(), e.version())).toList(),
                    d.plan().stream().map(p -> new LoanPlanLineResponse(p.line().dueDate(), p.line().interestRate(),
                            p.line().interest(), p.line().repayment(), p.line().specialRepayment(),
                            p.line().payment(), p.line().remainingDebt(),
                            p.payment() == null ? null : p.payment().paymentId(),
                            p.payment() == null ? null : p.payment().bookingDate(), p.paymentMissing())).toList(),
                    d.years().stream().map(y -> new LoanYearResponse(y.year(), y.interest(), y.repayment(),
                            y.debtAtYearEnd())).toList(),
                    d.currentDebt(), d.outlook().debtAtFixedInterestEnd(), d.outlook().neverRepaid());
        }
    }

    record LoanEventRequest(@NotNull LocalDate date, @NotNull EventType type,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @DecimalMin("0.000") @DecimalMax("99.999") @Digits(integer = 2, fraction = 3) BigDecimal interestRate,
            @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal instalment) {
    }

    record LoanPaymentRequest(@NotNull LocalDate dueDate, @NotNull Long paymentId) {
    }

    record LoanPaymentCandidateResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bookingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount, String counterpartyName,
            String purpose) {
    }

    record VersionRequest(@NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Integer version) {
    }

    @GetMapping
    @Operation(operationId = "listLoans", summary = "Loans, optionally of one property")
    List<LoanResponse> list(@RequestParam(required = false) Long propertyId) {
        return service.list(propertyId).stream().map(s -> LoanResponse.of(s.loan(), s.outlook())).toList();
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getLoan", summary = "A loan with its events, repayment plan and yearly sums")
    LoanDetailsResponse get(@PathVariable long id) {
        return LoanDetailsResponse.of(service.details(id));
    }

    @PostMapping
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createLoan", summary = "Record a loan")
    ResponseEntity<LoanDetailsResponse> create(@Valid @RequestBody LoanRequest request) {
        long id = service.create(request.data(), request.shares());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/loans/" + id))
                .body(LoanDetailsResponse.of(service.details(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "updateLoan", summary = "Change a loan")
    LoanDetailsResponse update(@PathVariable long id, @Valid @RequestBody LoanRequest request) {
        if (request.version() == null) {
            throw new org.opentenancy.shared.api.FieldValidationException("version", "NotNull");
        }
        service.update(id, request.version(), request.data(), request.shares());
        return LoanDetailsResponse.of(service.details(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteLoan", summary = "Delete a loan with its events and payment links")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/events")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "addLoanEvent", summary = "Special repayment, new interest rate or debt correction")
    LoanDetailsResponse addEvent(@PathVariable long id, @Valid @RequestBody LoanEventRequest request) {
        service.addEvent(id, new LoanPlan.Event(request.date(), request.type(), request.amount(),
                request.interestRate(), request.instalment()));
        return LoanDetailsResponse.of(service.details(id));
    }

    @DeleteMapping("/{id}/events/{eventId}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteLoanEvent", summary = "Remove a change of a loan")
    LoanDetailsResponse deleteEvent(@PathVariable long id, @PathVariable long eventId, @RequestParam int version) {
        service.deleteEvent(id, eventId, version);
        return LoanDetailsResponse.of(service.details(id));
    }

    @GetMapping("/{id}/payment-suggestions")
    @Operation(operationId = "suggestLoanPayments",
            summary = "Outgoing bank payments with the amount of an instalment within 10 days of its due date")
    List<LoanPaymentCandidateResponse> suggestions(@PathVariable long id, @RequestParam LocalDate dueDate) {
        return service.suggestions(id, dueDate).stream().map((PaymentCandidate p) ->
                new LoanPaymentCandidateResponse(p.id(), p.bookingDate(), p.amount(), p.counterpartyName(),
                        p.purpose())).toList();
    }

    @PostMapping("/{id}/payments")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "linkLoanPayment", summary = "Assign a bank payment to an instalment")
    LoanDetailsResponse linkPayment(@PathVariable long id, @Valid @RequestBody LoanPaymentRequest request) {
        service.linkPayment(id, request.dueDate(), request.paymentId());
        return LoanDetailsResponse.of(service.details(id));
    }

    @DeleteMapping("/{id}/payments")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "unlinkLoanPayment", summary = "Remove the bank payment of an instalment")
    LoanDetailsResponse unlinkPayment(@PathVariable long id, @RequestParam LocalDate dueDate) {
        service.unlinkPayment(id, dueDate);
        return LoanDetailsResponse.of(service.details(id));
    }
}
