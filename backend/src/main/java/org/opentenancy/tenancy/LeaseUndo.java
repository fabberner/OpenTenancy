package org.opentenancy.tenancy;

import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import org.opentenancy.tenancy.LeaseApi.LeaseUpdateRequest;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a lease's data (requirement 124), through {@link LeaseService#update} with its rules (period,
 * rent terms, units). Parties, rent terms and charges have their own functions and are not undone here.
 */
@Component
class LeaseUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("usage", "contract_date", "start_date", "end_date",
            "notice_period_months", "handover_of_keys_date", "move_in_date", "move_out_date", "key_return_date",
            "rent_type", "description", "index_base_month", "index_base_value", "rent_due_rule", "rent_due_day");

    private final LeaseService service;

    LeaseUndo(LeaseService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "lease";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        LeaseDetails details = service.get(recordId);
        Lease lease = details.lease();
        LeaseData d = lease.data();
        service.update(recordId, new LeaseUpdateRequest(
                details.units().stream().map(LeaseUnit::unitId).toList(),
                v.enumValue("usage", LeaseUsage.class, d.usage()),
                v.date("contract_date", d.contractDate()), v.date("start_date", d.startDate()),
                v.date("end_date", d.endDate()), v.integer("notice_period_months", d.noticePeriodMonths()),
                v.date("handover_of_keys_date", d.handoverOfKeysDate()), v.date("move_in_date", d.moveInDate()),
                v.date("move_out_date", d.moveOutDate()), v.date("key_return_date", d.keyReturnDate()),
                v.enumValue("rent_type", RentType.class, d.rentType()), v.text("description", d.description()),
                v.date("index_base_month", d.indexBaseMonth()), v.decimal("index_base_value", d.indexBaseValue()),
                v.enumValue("rent_due_rule", RentDueRule.class, d.rentDueRule()),
                v.integer("rent_due_day", d.rentDueDay()), null, lease.version()));
    }
}
