package org.opentenancy.accounting;

import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of a cost type (requirement 132), through {@link CostTypeService#update}. */
@Component
class CostTypeUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("name", "apportionable_by_default", "default_allocation_key",
            "active", "expense_group", "tax_category");

    private final CostTypeService service;
    private final CostTypeRepository repository;

    CostTypeUndo(CostTypeService service, CostTypeRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    @Override
    public String table() {
        return "cost_type";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        CostType c = repository.find(recordId).orElseThrow(CostTypeService::notFound);
        service.update(recordId, c.version(), v.text("name", c.name()),
                v.bool("apportionable_by_default", c.apportionableByDefault()),
                v.enumValue("default_allocation_key", AllocationKey.class, c.defaultKey()),
                v.bool("active", c.active()), v.enumValue("expense_group", ExpenseGroup.class, c.expenseGroup()),
                v.enumValue("tax_category", TaxCategory.class, c.taxCategory()));
    }
}
