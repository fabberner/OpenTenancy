package org.opentenancy.tickets;

import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.opentenancy.tickets.TicketRepository.TicketView;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a ticket's data (requirement 132, decision 373), through {@link TicketService#update}. The
 * status has its own course and is not set back; neither is the property.
 */
@Component
class TicketUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("building_id", "unit_id", "component_id", "title",
            "description", "priority", "reported_by_contact_id", "reported_at", "assignee_id", "vendor_contact_id",
            "cost_limit");

    private final TicketService service;

    TicketUndo(TicketService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "ticket";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        TicketView t = service.get(recordId);
        TicketData data = new TicketData(t.propertyId(), v.id("building_id", t.buildingId()),
                v.id("unit_id", t.unitId()), v.id("component_id", t.componentId()), v.text("title", t.title()),
                v.text("description", t.description()),
                v.enumValue("priority", TicketPriority.class, t.priority()),
                v.id("reported_by_contact_id", t.reportedByContactId()), v.date("reported_at", t.reportedAt()),
                v.id("assignee_id", t.assigneeId()), v.id("vendor_contact_id", t.vendorContactId()),
                v.decimal("cost_limit", t.costLimit()));
        service.update(recordId, t.version(), data);
    }
}
