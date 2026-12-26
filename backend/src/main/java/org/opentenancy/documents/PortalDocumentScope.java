package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.opentenancy.shared.time.BusinessDays;

import org.jooq.Condition;
import org.jooq.impl.DSL;

/**
 * What a portal user may see (ADR-019, requirement 032): as tenant the documents of their leases and of the properties
 * and units of their leases shared with tenants (former tenants only what was shared until the end of the lease);
 * their own contact and ticket documents; as owner the documents of their properties or units shared with owners
 * (documents of units only since their ownership began, former owners only what was shared until its end); as advisory
 * board member the bills of the community's property.
 */
public record PortalDocumentScope(Set<Long> leaseIds, long contactId, Set<Long> ticketIds,
        List<Rented> rented, List<Owned> owned, Set<Long> boardPropertyIds) {

    /**
     * An ownership: the whole property ({@code unitId} null) or one unit with the property's common documents;
     * {@code from} is its first day: documents of units shared before were meant for the previous owner. {@code until}
     * is the last day of an ended ownership (null while it lasts).
     */
    public record Owned(long propertyId, Long unitId, LocalDate from, LocalDate until) {

        boolean covers(Long documentUnitId, Instant sharedAt) {
            if (unitId != null && documentUnitId != null && !unitId.equals(documentUnitId)) {
                return false;
            }
            LocalDate shared = sharedAt == null ? null : BusinessDays.dayOf(sharedAt);
            boolean early = documentUnitId != null && from != null && (shared == null || shared.isBefore(from));
            return !early && (until == null || (shared != null && !shared.isAfter(until)));
        }
    }

    /**
     * A lease: its property and units; {@code until} is its last day once it has ended (null before): what is shared
     * for the house later is not for former tenants.
     */
    public record Rented(long propertyId, Set<Long> unitIds, LocalDate until) {

        public Rented {
            unitIds = Set.copyOf(unitIds);
        }

        boolean covers(Long documentUnitId, Instant sharedAt) {
            return (documentUnitId == null || unitIds.contains(documentUnitId))
                    && (until == null || (sharedAt != null && !BusinessDays.dayOf(sharedAt).isAfter(until)));
        }
    }

    public PortalDocumentScope {
        leaseIds = Set.copyOf(leaseIds);
        ticketIds = Set.copyOf(ticketIds);
        rented = List.copyOf(rented);
        owned = List.copyOf(owned);
        boardPropertyIds = Set.copyOf(boardPropertyIds);
    }

    /** A tenant scope without ownerships (requirement 027). */
    public PortalDocumentScope(Set<Long> leaseIds, long contactId, Set<Long> ticketIds, List<Rented> rented) {
        this(leaseIds, contactId, ticketIds, rented, List.of(), Set.of());
    }

    Condition condition() {
        List<Condition> tenantConditions = new ArrayList<>(List.of(DOCUMENT.LEASE_ID.in(leaseIds)));
        for (Rented r : rented) {
            Condition c = DOCUMENT.PROPERTY_ID.eq(r.propertyId())
                    .and(DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.in(r.unitIds())));
            tenantConditions.add(r.until() == null ? c : c.and(sharedUntil(r.until())));
        }
        Condition tenants = DOCUMENT.PORTAL_AUDIENCE.in(PortalAudience.TENANTS.name(), PortalAudience.BOTH.name())
                .and(DSL.or(tenantConditions));
        Condition personal = DOCUMENT.PORTAL_AUDIENCE.ne(PortalAudience.NONE.name())
                .and(DOCUMENT.CONTACT_ID.eq(contactId).or(DOCUMENT.TICKET_ID.in(ticketIds)));
        List<Condition> ownerConditions = new ArrayList<>();
        for (Owned o : owned) {
            Condition c = DOCUMENT.PROPERTY_ID.eq(o.propertyId());
            if (o.unitId() != null) {
                c = c.and(DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.eq(o.unitId())));
            }
            if (o.from() != null) {
                c = c.and(DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.SHARED_AT.ge(BusinessDays.startOf(o.from()))));
            }
            if (o.until() != null) {
                c = c.and(sharedUntil(o.until()));
            }
            ownerConditions.add(c);
        }
        Condition owners = ownerConditions.isEmpty() ? DSL.falseCondition()
                : DOCUMENT.PORTAL_AUDIENCE.in(PortalAudience.OWNERS.name(), PortalAudience.BOTH.name())
                        .and(DSL.or(ownerConditions));
        Condition board = boardPropertyIds.isEmpty() ? DSL.falseCondition()
                : DOCUMENT.PROPERTY_ID.in(boardPropertyIds).and(DOCUMENT.CATEGORY.eq(DocumentCategory.BILL.name()));
        return DSL.or(tenants, personal, owners, board);
    }

    private static Condition sharedUntil(LocalDate day) {
        return DOCUMENT.SHARED_AT.lt(BusinessDays.startOf(day.plusDays(1)));
    }

    boolean contains(Document document) {
        DocumentTarget t = document.target();
        PortalAudience audience = document.portalAudience();
        if (t.contactId() != null) {
            return audience != PortalAudience.NONE && t.contactId() == contactId;
        }
        if (t.ticketId() != null) {
            return audience != PortalAudience.NONE && ticketIds.contains(t.ticketId());
        }
        if (t.leaseId() != null) {
            return audience.tenants() && leaseIds.contains(t.leaseId());
        }
        if (audience.tenants() && rented.stream().anyMatch(r -> r.propertyId() == t.propertyId()
                && r.covers(t.unitId(), document.sharedAt()))) {
            return true;
        }
        if (audience.owners() && owned.stream().anyMatch(o -> o.propertyId() == t.propertyId()
                && o.covers(t.unitId(), document.sharedAt()))) {
            return true;
        }
        return document.category() == DocumentCategory.BILL && boardPropertyIds.contains(t.propertyId());
    }
}
