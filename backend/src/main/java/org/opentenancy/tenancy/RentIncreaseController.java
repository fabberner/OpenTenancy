package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.RentIncreaseRepository.Kind;
import org.opentenancy.tenancy.RentIncreaseRepository.RentIncrease;
import org.opentenancy.tenancy.RentIncreaseRepository.Status;
import org.opentenancy.tenancy.RentIncreaseService.Option;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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

/** Rent adjustments: overview, index and comparative rent increases, price index (requirement 010). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Rent adjustments")
class RentIncreaseController {

    private static final String INCREASES = "/leases/{leaseId}/rent-increases";
    private static final String INCREASE = INCREASES + "/{id}";

    private final RentIncreaseService service;

    RentIncreaseController(RentIncreaseService service) {
        this.service = service;
    }

    record PriceIndexValueDto(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "First day of the month") @NotNull
            LocalDate month,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.1")
            @Digits(integer = 4, fraction = 1) BigDecimal value) {
    }

    record AdjustmentOptionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenantNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) RentType rentType,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal currentBaseRent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Start of the last rent change")
            LocalDate lastChange,
            @Schema(description = "Comparative rent: earliest receipt of the declaration") LocalDate earliestDeclaration,
            @Schema(description = "Earliest date a new rent can take effect") LocalDate earliestEffect,
            @Schema(description = "Index: rent from the latest index; comparative: capping limit")
            BigDecimal maxBaseRent,
            LocalDate latestIndexMonth,
            BigDecimal latestIndexValue,
            BigDecimal indexBase,
            @Schema(description = "Stepped rent: next step") LocalDate nextStepDate,
            BigDecimal nextStepBaseRent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Subsidized housing: no increase possible")
            boolean subsidized,
            @Schema(description = "Status of an open increase") Status openIncreaseStatus,
            @Schema(description = "ID of the open increase, e.g. for bulk letters") Long openIncreaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId) {

        static AdjustmentOptionResponse of(Option o) {
            Lease lease = o.lease().lease();
            return new AdjustmentOptionResponse(lease.id(), lease.reference(), lease.propertyName(),
                    o.lease().unitNames(), o.lease().tenantNames(), o.rentType(), o.currentBaseRent(),
                    o.lastChange(), o.earliestDeclaration(), o.earliestEffect(), o.maxBaseRent(),
                    o.latestIndex() == null ? null : o.latestIndex().month(),
                    o.latestIndex() == null ? null : o.latestIndex().value(), o.indexBase(),
                    o.nextStep() == null ? null : o.nextStep().validFrom(),
                    o.nextStep() == null ? null : o.nextStep().amountOf(RentComponentType.BASE_RENT), o.subsidized(),
                    o.open() == null ? null : o.open().status(), o.open() == null ? null : o.open().id(),
                    lease.propertyId());
        }

        @Override
        public String toString() {
            return "AdjustmentOptionResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    record RentIncreaseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal currentBaseRent,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal newBaseRent,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal maxBaseRent,
            LocalDate indexOldMonth,
            BigDecimal indexOldValue,
            LocalDate indexNewMonth,
            BigDecimal indexNewValue,
            String justification,
            LocalDate receivedDate,
            LocalDate consentDeadline,
            LocalDate consentDate,
            LocalDate effectiveDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static RentIncreaseResponse of(RentIncrease i) {
            return new RentIncreaseResponse(i.id(), i.leaseId(), i.kind(), i.status(), i.currentBaseRent(),
                    i.newBaseRent(), i.maxBaseRent(), i.indexOldMonth(), i.indexOldValue(), i.indexNewMonth(),
                    i.indexNewValue(), i.justification(), i.receivedDate(), i.consentDeadline(), i.consentDate(),
                    i.effectiveDate(), i.version());
        }
    }

    record RentIncreaseRequest(
            @NotNull Kind kind,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal newBaseRent,
            @Schema(description = "Comparative rent: required, e.g. rent index field and value")
            @Size(max = 2000) String justification,
            @Schema(description = "Index rent: month of the new index") LocalDate indexNewMonth) {
    }

    record DeclareRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Date the tenant received the declaration")
            @NotNull LocalDate receivedDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record ConsentRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate consentDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record IncreaseVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping("/price-index")
    @Operation(operationId = "listPriceIndexValues", summary = "Consumer price index values, newest first")
    List<PriceIndexValueDto> indexValues() {
        return service.indexValues().stream().map(v -> new PriceIndexValueDto(v.month(), v.value())).toList();
    }

    @PutMapping("/price-index")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "savePriceIndexValue", summary = "Record or correct the index value of a month")
    PriceIndexValueDto saveIndexValue(@Valid @RequestBody PriceIndexValueDto request) {
        service.saveIndexValue(request.month(), request.value());
        return new PriceIndexValueDto(request.month().withDayOfMonth(1), request.value());
    }

    @DeleteMapping("/price-index")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deletePriceIndexValue", summary = "Delete the index value of a month")
    ResponseEntity<Void> deleteIndexValue(@RequestParam LocalDate month) {
        service.deleteIndexValue(month);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/rent-adjustments")
    @Operation(operationId = "listRentAdjustments",
            summary = "Running leases with the next possible rent adjustment, the earliest first")
    List<AdjustmentOptionResponse> overview() {
        return service.overview().stream().map(AdjustmentOptionResponse::of).toList();
    }

    @GetMapping(INCREASES)
    @Operation(operationId = "listRentIncreases", summary = "Rent increases of the lease, newest first")
    List<RentIncreaseResponse> list(@PathVariable long leaseId) {
        return service.list(leaseId).stream().map(RentIncreaseResponse::of).toList();
    }

    @PostMapping(INCREASES)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createRentIncrease", summary = "Prepare an index or comparative rent increase")
    ResponseEntity<RentIncreaseResponse> create(@PathVariable long leaseId,
            @Valid @RequestBody RentIncreaseRequest request) {
        RentIncreaseResponse created = RentIncreaseResponse.of(service.create(leaseId, request.kind(),
                request.newBaseRent(), request.justification(), request.indexNewMonth()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/leases/" + leaseId + "/rent-increases/"
                + created.id())).body(created);
    }

    @PostMapping(INCREASE + "/declare")
    @PreAuthorize(Permissions.LEASE_APPROVE)
    @Operation(operationId = "declareRentIncrease",
            summary = "Record the receipt of the declaration; index increases take effect, comparative ones await consent")
    RentIncreaseResponse declare(@PathVariable long leaseId, @PathVariable long id,
            @Valid @RequestBody DeclareRequest request) {
        return RentIncreaseResponse.of(service.declare(leaseId, id, request.version(), request.receivedDate()));
    }

    @PostMapping(INCREASE + "/consent")
    @PreAuthorize(Permissions.LEASE_APPROVE)
    @Operation(operationId = "consentRentIncrease", summary = "Record the tenant's consent to a comparative rent")
    RentIncreaseResponse consent(@PathVariable long leaseId, @PathVariable long id,
            @Valid @RequestBody ConsentRequest request) {
        return RentIncreaseResponse.of(service.consent(leaseId, id, request.version(), request.consentDate()));
    }

    @PostMapping(INCREASE + "/reject")
    @PreAuthorize(Permissions.LEASE_APPROVE)
    @Operation(operationId = "rejectRentIncrease", summary = "The tenant refused or did not consent in time")
    RentIncreaseResponse reject(@PathVariable long leaseId, @PathVariable long id,
            @Valid @RequestBody IncreaseVersionRequest request) {
        return RentIncreaseResponse.of(service.reject(leaseId, id, request.version()));
    }

    @PostMapping(INCREASE + "/cancel")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "cancelRentIncrease", summary = "Cancel a draft or declared increase")
    RentIncreaseResponse cancel(@PathVariable long leaseId, @PathVariable long id,
            @Valid @RequestBody IncreaseVersionRequest request) {
        return RentIncreaseResponse.of(service.cancel(leaseId, id, request.version()));
    }
}
