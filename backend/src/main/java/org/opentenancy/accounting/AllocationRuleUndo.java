package org.opentenancy.accounting;

import org.opentenancy.accounting.CostTypeRepository.Rule;
import org.opentenancy.accounting.CostTypeService.RuleData;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of an allocation rule of a property (requirement 132), through {@link CostTypeService#updateRule}.
 * The chosen units and the parts of a mixed key are their own records and stay as they are.
 */
@Component
class AllocationRuleUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("cost_type_id", "allocation_key", "unit_scope", "meter_type",
            "valid_from");

    private final CostTypeService service;
    private final CostTypeRepository repository;

    AllocationRuleUndo(CostTypeService service, CostTypeRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    @Override
    public String table() {
        return "cost_allocation_rule";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        long propertyId = repository.propertyOfRule(recordId).orElseThrow(CostTypeService::notFound);
        Rule r = repository.rules(propertyId).stream().filter(rule -> rule.id() == recordId).findFirst()
                .orElseThrow(CostTypeService::notFound);
        service.updateRule(propertyId, recordId, r.version(), new RuleData(v.id("cost_type_id", r.costTypeId()),
                v.enumValue("allocation_key", AllocationKey.class, r.key()),
                v.enumValue("unit_scope", UnitScope.class, r.scope()), v.text("meter_type", r.meterType()),
                r.unitIds(), v.date("valid_from", r.validFrom()), r.parts()));
    }
}
