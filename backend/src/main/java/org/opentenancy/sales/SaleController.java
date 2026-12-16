package org.opentenancy.sales;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.sales.SalePlan.ItemPlan;
import org.opentenancy.sales.SaleRepository.ItemView;
import org.opentenancy.sales.SaleRepository.LeaseInfo;
import org.opentenancy.sales.SaleRepository.SaleView;
import org.opentenancy.sales.SaleService.BuyerInput;
import org.opentenancy.sales.SaleService.Check;
import org.opentenancy.sales.SaleService.ItemInput;
import org.opentenancy.sales.SaleService.SaleInput;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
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

/** Purchase and sale (change of owner, requirement 063). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Sales")
class SaleController {

    /** Recording changes the ownerships and starts the process (decision 190: administrators and managers). */
    private static final String RECORD = Permissions.SALE_RECORD;

    private final SaleService service;

    SaleController(SaleService service) {
        this.service = service;
    }

    record SaleBuyerRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) Integer shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) Integer shareDenominator) {
    }

    record SaleItemRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The seller's ownership (unit or property)")
            @NotNull Long sellerOwnershipId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) Integer soldShareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) Integer soldShareDenominator,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotEmpty @Size(max = 20) List<@Valid SaleBuyerRequest> buyers) {
    }

    record SaleRequest(
            @Schema(description = "Date of the purchase contract") LocalDate contractDate,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Transfer of benefits and burdens")
            @NotNull LocalDate transferDate,
            @Schema(description = "Entry in the land register, if already known") LocalDate landRegisterDate,
            @Schema(description = "First sale of a let flat after the division into condominiums (§ 577 BGB)")
            Boolean firstSaleAfterDivision,
            @Size(max = 2000) String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotEmpty @Size(max = 100) List<@Valid SaleItemRequest> items) {

        SaleInput input() {
            return new SaleInput(contractDate, transferDate, landRegisterDate,
                    Boolean.TRUE.equals(firstSaleAfterDivision), description, items.stream()
                    .map(i -> new ItemInput(i.sellerOwnershipId(), i.soldShareNumerator(), i.soldShareDenominator(),
                            i.buyers().stream().map(b -> new BuyerInput(b.contactId(), b.shareNumerator(),
                                    b.shareDenominator())).toList())).toList());
        }
    }

    record SaleOwnershipChange(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "END, REMAINING or BUYER") String kind,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String share,
            LocalDate validFrom,
            LocalDate validTo) {
    }

    record SaleLeaseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tenants,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> units,
            String depositType,
            BigDecimal depositAmount,
            LocalDate depositReceived) {

        static SaleLeaseResponse of(LeaseInfo l) {
            return new SaleLeaseResponse(l.leaseId(), l.reference(), l.tenants(), l.units(), l.depositType(),
                    l.depositAmount(), l.depositReceived());
        }
    }

    record SaleAccountSplit(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The seller's account, e.g. W-000003")
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openAtTransfer) {
    }

    record SaleWarning(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "HOUSE_MONEY_ARREARS, OWNER_STATEMENT_FINAL, "
                    + "OWNER_STATEMENT_DRAFT, RUNNING_PROCESSES, SHARES_INCOMPLETE") String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> params) {
    }

    record SaleCheckResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleOwnershipChange> changes,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleLeaseResponse> leases,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleAccountSplit> accounts,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleWarning> warnings,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Process steps skipped, with the reason")
            List<String> skippedSteps) {

        static SaleCheckResponse of(Check check) {
            List<SaleOwnershipChange> changes = new java.util.ArrayList<>();
            for (ItemPlan plan : check.plans()) {
                var seller = check.sellers().get(plan.item().seller().ownershipId());
                String unit = seller.unitId() == null ? null : check.unitNames().get(seller.unitId());
                changes.add(new SaleOwnershipChange("END", seller.unitId(), unit, seller.ownerContactId(),
                        seller.ownerName(), seller.shareNumerator() + "/" + seller.shareDenominator(),
                        seller.validFrom(), plan.sellerEnds()));
                if (plan.remaining() != null) {
                    changes.add(new SaleOwnershipChange("REMAINING", seller.unitId(), unit, seller.ownerContactId(),
                            seller.ownerName(), plan.remaining().share().toString(), plan.remaining().validFrom(),
                            plan.remaining().validTo()));
                }
                plan.buyers().forEach(b -> changes.add(new SaleOwnershipChange("BUYER", b.unitId(), unit,
                        b.contactId(), check.contactNames().getOrDefault(b.contactId(), ""), b.share().toString(),
                        b.validFrom(), b.validTo())));
            }
            return new SaleCheckResponse(changes, check.leases().stream().map(SaleLeaseResponse::of).toList(),
                    check.accounts().stream().map(a -> new SaleAccountSplit(a.unitId(), a.unitName(), a.reference(),
                            a.openAtTransfer())).toList(),
                    check.warnings().stream().map(w -> new SaleWarning(w.code(), w.params())).toList(),
                    check.notApplicable().values().stream().sorted().toList());
        }
    }

    record SaleBuyerResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String share) {
    }

    record SaleItemResponse(
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sellerContactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String sellerName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String soldShare,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean unitAccountSplit,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleBuyerResponse> buyers) {

        static SaleItemResponse of(ItemView i) {
            return new SaleItemResponse(i.unitId(), i.unitName(), i.sellerContactId(), i.sellerName(),
                    i.soldNumerator() + "/" + i.soldDenominator(), i.unitAccountSplit(), i.buyers().stream()
                    .map(b -> new SaleBuyerResponse(b.contactId(), b.name(),
                            b.shareNumerator() + "/" + b.shareDenominator())).toList());
        }
    }

    record SaleResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            LocalDate contractDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate transferDate,
            LocalDate landRegisterDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean firstSaleAfterDivision,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "RECORDED or CANCELLED") String status,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SaleItemResponse> items,
            @Schema(description = "Only on the sale page") List<SaleLeaseResponse> leases,
            Long processId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Only the first process step is done")
            boolean undoable,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record SaleLandRegisterRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate landRegisterDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record SaleCancelRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 2000) String reason,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record SaleConsentRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long contactId) {
    }

    record SaleLettersResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int letters,
            Long documentId) {
    }

    private SaleResponse detail(SaleView sale) {
        return new SaleResponse(sale.id(), sale.propertyId(), sale.propertyName(), sale.contractDate(),
                sale.transferDate(), sale.landRegisterDate(), sale.firstSaleAfterDivision(), sale.status(),
                sale.description(), sale.items().stream().map(SaleItemResponse::of).toList(),
                service.leases(sale).stream().map(SaleLeaseResponse::of).toList(),
                service.processId(sale.id()).orElse(null), service.undoable(sale), sale.version());
    }

    private static SaleResponse summary(SaleView sale) {
        return new SaleResponse(sale.id(), sale.propertyId(), sale.propertyName(), sale.contractDate(),
                sale.transferDate(), sale.landRegisterDate(), sale.firstSaleAfterDivision(), sale.status(),
                sale.description(), sale.items().stream().map(SaleItemResponse::of).toList(), null, null, false,
                sale.version());
    }

    @GetMapping("/properties/{propertyId}/sales")
    @Operation(operationId = "listSales", summary = "Sales of a property, newest transfer first; with unitId those of a unit")
    List<SaleResponse> list(@PathVariable long propertyId, @RequestParam(required = false) Long unitId) {
        return service.list(propertyId, unitId).stream().map(SaleController::summary).toList();
    }

    @PostMapping("/properties/{propertyId}/sales/check")
    @PreAuthorize(RECORD)
    @Operation(operationId = "checkSale", summary = "What a sale would change, with warnings (step 4 of the wizard)")
    SaleCheckResponse check(@PathVariable long propertyId, @Valid @RequestBody SaleRequest request) {
        return SaleCheckResponse.of(service.check(propertyId, request.input()));
    }

    @PostMapping("/properties/{propertyId}/sales")
    @PreAuthorize(RECORD)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "recordSale",
            summary = "Record a sale: change the ownerships and unit accounts and start the process")
    SaleResponse record(@PathVariable long propertyId, @Valid @RequestBody SaleRequest request,
            UserAuthentication authentication) {
        return detail(service.record(propertyId, request.input(), authentication.user().userId()));
    }

    @GetMapping("/sales/{id}")
    @Operation(operationId = "getSale", summary = "A sale with its items, leases and process")
    SaleResponse get(@PathVariable long id) {
        return detail(service.get(id));
    }

    @PutMapping("/sales/{id}/land-register-date")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "setSaleLandRegisterDate", summary = "Record the date of the land register entry")
    SaleResponse landRegisterDate(@PathVariable long id, @Valid @RequestBody SaleLandRegisterRequest request) {
        return detail(service.setLandRegisterDate(id, request.version(), request.landRegisterDate()));
    }

    @PostMapping("/sales/{id}/tenant-letters")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "writeSaleTenantLetters",
            summary = "Write the change of landlord to all leases of the sold units (§ 566 BGB)")
    SaleLettersResponse tenantLetters(@PathVariable long id) {
        return new SaleLettersResponse(service.writeTenantLetters(id), null);
    }

    @PostMapping("/sales/{id}/consent-letter")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "writeSaleConsentLetter", summary = "Write the administrator's consent (§ 12 WEG)")
    SaleLettersResponse consentLetter(@PathVariable long id, @Valid @RequestBody SaleConsentRequest request) {
        return new SaleLettersResponse(1, service.writeConsentLetter(id, request.contactId()));
    }

    @PostMapping("/sales/{id}/cancellation")
    @PreAuthorize(RECORD)
    @Operation(operationId = "cancelSale",
            summary = "Undo a sale while only the first process step is done; the ownerships are as before")
    SaleResponse cancel(@PathVariable long id, @Valid @RequestBody SaleCancelRequest request,
            UserAuthentication authentication) {
        return detail(service.cancel(id, request.version(), request.reason(), authentication.user().userId()));
    }
}
