package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.jooq.Condition;
import org.jooq.impl.DSL;

/**
 * What a portal user may see (ADR-019, requirement 032): as tenant the documents of their leases and of the properties
 * and units of their leases shared with tenants; their own contact and ticket documents; as owner the documents of
 * their properties or units shared with owners (former owners only what was shared until the end of their ownership);
 * as advisory board member the bills of the community's property.
 */
public record PortalDocumentScope(Set<Long> leaseIds, long contactId, Set<Long> ticketIds, Set<Long> propertyIds,
        Set<Long> unitIds, List<Owned> owned, Set<Long> boardPropertyIds) {

    /**
     * An ownership: the whole property ({@code unitId} null) or one unit with the property's common documents;
     * {@code until} is the last day of an ended ownership (null while it lasts).
     */
    public record Owned(long propertyId, Long unitId, LocalDate until) {
    }

    public PortalDocumentScope {
        leaseIds = Set.copyOf(leaseIds);
        ticketIds = Set.copyOf(ticketIds);
        propertyIds = Set.copyOf(propertyIds);
        unitIds = Set.copyOf(unitIds);
        owned = List.copyOf(owned);
        boardPropertyIds = Set.copyOf(boardPropertyIds);
    }

    /** A tenant scope without ownerships (requirement 027). */
    public PortalDocumentScope(Set<Long> leaseIds, long contactId, Set<Long> ticketIds, Set<Long> propertyIds,
            Set<Long> unitIds) {
        this(leaseIds, contactId, ticketIds, propertyIds, unitIds, List.of(), Set.of());
    }

    Condition condition() {
        Condition tenants = DOCUMENT.PORTAL_AUDIENCE.in(PortalAudience.TENANTS.name(), PortalAudience.BOTH.name())
                .and(DSL.or(DOCUMENT.LEASE_ID.in(leaseIds), DOCUMENT.PROPERTY_ID.in(propertyIds)
                        .and(DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.in(unitIds)))));
        Condition personal = DOCUMENT.PORTAL_AUDIENCE.ne(PortalAudience.NONE.name())
                .and(DOCUMENT.CONTACT_ID.eq(contactId).or(DOCUMENT.TICKET_ID.in(ticketIds)));
        List<Condition> ownerConditions = new ArrayList<>();
        for (Owned o : owned) {
            Condition c = DOCUMENT.PROPERTY_ID.eq(o.propertyId());
            if (o.unitId() != null) {
                c = c.and(DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.eq(o.unitId())));
            }
            if (o.until() != null) {
                c = c.and(DOCUMENT.SHARED_AT.lt(o.until().plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)));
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
        if (audience.tenants() && propertyIds.contains(t.propertyId())
                && (t.unitId() == null || unitIds.contains(t.unitId()))) {
            return true;
        }
        if (audience.owners() && owned.stream().anyMatch(o -> o.propertyId() == t.propertyId()
                && (o.unitId() == null || t.unitId() == null || o.unitId().equals(t.unitId()))
                && (o.until() == null || (document.sharedAt() != null
                        && !document.sharedAt().atOffset(ZoneOffset.UTC).toLocalDate().isAfter(o.until()))))) {
            return true;
        }
        return document.category() == DocumentCategory.BILL && boardPropertyIds.contains(t.propertyId());
    }
}
