package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;

import org.opentenancy.accounting.ChargeService.ManualCharge;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.RentComponentType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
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

/** Charges and account of a lease (requirement 007). */
@RestController
@RequestMapping(ApiPaths.BASE + "/leases/{leaseId}")
@Tag(name = "Charges")
class ChargeController {

    private final ChargeService service;

    ChargeController(ChargeService service) {
        this.service = service;
    }

    record ChargeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) ChargeType type,
            RentComponentType rentComponentType,
            @Schema(requiredMode = RequiredMode.REQUIRED) ChargeOrigin origin,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal paidAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ChargeResponse of(Charge c) {
            return new ChargeResponse(c.id(), c.type(), c.rentComponentType(), c.origin(), c.periodFrom(),
                    c.periodTo(), c.amount(), c.dueDate(), c.description(), c.paidAmount(), c.openAmount(),
                    c.version());
        }
    }

    record AccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Charges due up to today")
            BigDecimal charged,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal paid,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Charged minus paid; negative is credit")
            BigDecimal balance) {
    }

    record ManualChargeRequest(
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate dueDate,
            LocalDate periodFrom,
            LocalDate periodTo,
            @NotBlank @Size(max = 500) String description,
            @Schema(description = "Required for updates") Integer version) {

        ManualCharge toCharge() {
            return new ManualCharge(amount, dueDate, periodFrom, periodTo, description.strip());
        }
    }

    @GetMapping("/charges")
    @Operation(operationId = "listCharges", summary = "Charges of the lease",
            description = "Sortable by dueDate, periodFrom, amount.")
    PageResponse<ChargeResponse> list(@PathVariable long leaseId, @Valid @ParameterObject PageQuery query) {
        return service.list(leaseId, query).map(ChargeResponse::of);
    }

    @GetMapping("/account")
    @Operation(operationId = "getLeaseAccount", summary = "Charged, paid and balance of the lease up to today")
    AccountResponse account(@PathVariable long leaseId) {
        ChargeService.Balance balance = service.balance(leaseId);
        return new AccountResponse(balance.charged(), balance.paid(), balance.open());
    }

    @PostMapping("/charges")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createCharge", summary = "Record a manual charge, e.g. a key replacement")
    ResponseEntity<ChargeResponse> create(@PathVariable long leaseId,
            @Valid @RequestBody ManualChargeRequest request) {
        ChargeResponse created = ChargeResponse.of(service.createManual(leaseId, request.toCharge()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/leases/" + leaseId + "/charges/" + created.id()))
                .body(created);
    }

    @PutMapping("/charges/{chargeId}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "updateCharge", summary = "Change a manual charge")
    ChargeResponse update(@PathVariable long leaseId, @PathVariable long chargeId,
            @Valid @RequestBody ManualChargeRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return ChargeResponse.of(service.updateManual(leaseId, chargeId, request.version(), request.toCharge()));
    }

    @DeleteMapping("/charges/{chargeId}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteCharge", summary = "Delete a manual charge")
    ResponseEntity<Void> delete(@PathVariable long leaseId, @PathVariable long chargeId,
            @RequestParam int version) {
        service.deleteManual(leaseId, chargeId, version);
        return ResponseEntity.noContent().build();
    }
}
