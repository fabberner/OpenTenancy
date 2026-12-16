package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.CostTypeRepository.AllocationValue;
import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.accounting.CostTypeRepository.Rule;
import org.opentenancy.accounting.CostTypeService.RuleData;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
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

/** Cost types, allocation rules and allocation values (requirement 011). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Cost types")
class CostTypeController {

    private static final String RULES = "/properties/{propertyId}/allocation-rules";
    private static final String VALUES = "/properties/{propertyId}/allocation-values";

    private final CostTypeService service;

    CostTypeController(CostTypeService service) {
        this.service = service;
    }

    record CostTypeRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull Boolean apportionableByDefault,
            @NotNull AllocationKey defaultAllocationKey,
            @Schema(description = "Updates only; inactive types are not offered for new bills") Boolean active,
            @Schema(description = "Expense group (requirement 067); empty: operating costs if apportionable, "
                    + "else other; unchanged on updates") ExpenseGroup expenseGroup,
            @Schema(description = "Tax category (requirement 071); empty: the default of the group")
            TaxCategory taxCategory,
            @Schema(description = "Required for updates") Integer version) {
    }

    record CostTypeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean apportionableByDefault,
            @Schema(requiredMode = RequiredMode.REQUIRED) AllocationKey defaultAllocationKey,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = RequiredMode.REQUIRED) ExpenseGroup expenseGroup,
            @Schema(requiredMode = RequiredMode.REQUIRED) TaxCategory taxCategory,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Bills of the type can be passed on to tenants (operating and heating costs)")
            boolean apportionableGroup,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static CostTypeResponse of(CostType c) {
            return new CostTypeResponse(c.id(), c.code(), c.name(), c.apportionableByDefault(), c.defaultKey(),
                    c.active(), c.expenseGroup(), c.taxCategory(), c.expenseGroup().apportionable(), c.version());
        }
    }

    @Schema(description = "A part of a mixed key (requirement 074): key, meter type for consumption, percentage")
    record AllocationKeyPartDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull AllocationKey allocationKey,
            @Size(max = 30) String meterType,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.01")
            @Digits(integer = 3, fraction = 2) BigDecimal percent) {

        static AllocationKeyPartDto of(StatementCalculator.KeyPart p) {
            return new AllocationKeyPartDto(p.key(), p.meterType(), p.percent());
        }

        StatementCalculator.KeyPart toPart() {
            return new StatementCalculator.KeyPart(allocationKey, meterType, percent);
        }
    }

    record AllocationRuleRequest(
            @NotNull Long costTypeId,
            @NotNull AllocationKey allocationKey,
            @NotNull UnitScope unitScope,
            @Schema(description = "Consumption key: meter type, e.g. COLD_WATER") @Size(max = 30) String meterType,
            @Schema(description = "Scope SELECTED: the participating units") List<@NotNull Long> unitIds,
            @NotNull LocalDate validFrom,
            @Schema(description = "Key MIXED: two or three parts adding up to 100 %")
            @Size(max = 3) List<@Valid @NotNull AllocationKeyPartDto> parts,
            @Schema(description = "Required for updates") Integer version) {

        RuleData toData() {
            return new RuleData(costTypeId, allocationKey, unitScope, meterType, unitIds, validFrom,
                    parts == null ? List.of() : parts.stream().map(AllocationKeyPartDto::toPart).toList());
        }
    }

    record AllocationRuleResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long costTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) AllocationKey allocationKey,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitScope unitScope,
            String meterType,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> unitIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Parts of a mixed key; empty otherwise")
            List<AllocationKeyPartDto> parts,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static AllocationRuleResponse of(Rule r) {
            return new AllocationRuleResponse(r.id(), r.costTypeId(), r.key(), r.scope(), r.meterType(), r.unitIds(),
                    r.validFrom(), r.parts().stream().map(AllocationKeyPartDto::of).toList(), r.version());
        }
    }

    record AllocationValueRequest(
            @NotNull Long unitId,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal value,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(description = "Required for updates") Integer version) {
    }

    record AllocationValueResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) AllocationKey allocationKey,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal value,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static AllocationValueResponse of(AllocationValue v) {
            return new AllocationValueResponse(v.id(), v.unitId(), v.key(), v.value(), v.validFrom(), v.validTo(),
                    v.version());
        }
    }

    @GetMapping("/cost-types")
    @Operation(operationId = "listCostTypes", summary = "Cost type catalogue of the organization")
    List<CostTypeResponse> list() {
        return service.list().stream().map(CostTypeResponse::of).toList();
    }

    @PostMapping("/cost-types")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createCostType", summary = "Add an own cost type")
    ResponseEntity<CostTypeResponse> create(@Valid @RequestBody CostTypeRequest request) {
        CostTypeResponse created = CostTypeResponse.of(service.create(request.name().strip(),
                request.apportionableByDefault(), request.defaultAllocationKey(), request.expenseGroup(),
                request.taxCategory()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/cost-types/" + created.id())).body(created);
    }

    @PutMapping("/cost-types/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateCostType", summary = "Rename, change defaults or deactivate a cost type")
    CostTypeResponse update(@PathVariable long id, @Valid @RequestBody CostTypeRequest request) {
        return CostTypeResponse.of(service.update(id, version(request.version()), request.name().strip(),
                request.apportionableByDefault(), request.defaultAllocationKey(),
                request.active() == null || request.active(), request.expenseGroup(), request.taxCategory()));
    }

    @GetMapping(RULES)
    @Operation(operationId = "listAllocationRules", summary = "Allocation rules of the property")
    List<AllocationRuleResponse> rules(@PathVariable long propertyId) {
        return service.rules(propertyId).stream().map(AllocationRuleResponse::of).toList();
    }

    @PostMapping(RULES)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createAllocationRule", summary = "Set the key and the units of a cost type")
    ResponseEntity<AllocationRuleResponse> createRule(@PathVariable long propertyId,
            @Valid @RequestBody AllocationRuleRequest request) {
        AllocationRuleResponse created = AllocationRuleResponse.of(service.createRule(propertyId, request.toData()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/allocation-rules/"
                + created.id())).body(created);
    }

    @PutMapping(RULES + "/{ruleId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateAllocationRule", summary = "Change an allocation rule")
    AllocationRuleResponse updateRule(@PathVariable long propertyId, @PathVariable long ruleId,
            @Valid @RequestBody AllocationRuleRequest request) {
        return AllocationRuleResponse.of(service.updateRule(propertyId, ruleId, version(request.version()),
                request.toData()));
    }

    @DeleteMapping(RULES + "/{ruleId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteAllocationRule", summary = "Delete an allocation rule (the default applies again)")
    ResponseEntity<Void> deleteRule(@PathVariable long propertyId, @PathVariable long ruleId,
            @RequestParam int version) {
        service.deleteRule(propertyId, ruleId, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(VALUES)
    @Operation(operationId = "listAllocationValues", summary = "Co-ownership shares of the property's units")
    List<AllocationValueResponse> values(@PathVariable long propertyId) {
        return service.values(propertyId).stream().map(AllocationValueResponse::of).toList();
    }

    @PostMapping(VALUES)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createAllocationValue", summary = "Record the co-ownership share of a unit")
    ResponseEntity<AllocationValueResponse> createValue(@PathVariable long propertyId,
            @Valid @RequestBody AllocationValueRequest request) {
        AllocationValueResponse created = AllocationValueResponse.of(service.createValue(propertyId,
                request.unitId(), request.value(), request.validFrom(), request.validTo()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId
                + "/allocation-values/" + created.id())).body(created);
    }

    @PutMapping(VALUES + "/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateAllocationValue", summary = "Change a co-ownership share")
    AllocationValueResponse updateValue(@PathVariable long propertyId, @PathVariable long id,
            @Valid @RequestBody AllocationValueRequest request) {
        return AllocationValueResponse.of(service.updateValue(propertyId, id, version(request.version()),
                request.value(), request.validFrom(), request.validTo()));
    }

    @DeleteMapping(VALUES + "/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteAllocationValue", summary = "Delete a co-ownership share")
    ResponseEntity<Void> deleteValue(@PathVariable long propertyId, @PathVariable long id,
            @RequestParam int version) {
        service.deleteValue(propertyId, id, version);
        return ResponseEntity.noContent().build();
    }

    private static int version(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }
}
