package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the tenant portal shows of leases (requirement 027, ADR-019): only leases where the contact is a tenant, only
 * fields meant for the tenant (no internal notes, no other parties). Requires the tenant to be bound.
 */
@Component
public class PortalLeaseQuery {

    private final DSLContext dsl;
    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final Clock clock;

    PortalLeaseQuery(DSLContext dsl, LeaseRepository leases, LeasePartsRepository parts, Clock clock) {
        this.dsl = dsl;
        this.leases = leases;
        this.parts = parts;
        this.clock = clock;
    }

    public record PortalUnit(long unitId, String name, String type, long buildingId, String buildingName,
            BigDecimal areaSqm) {
    }

    public record PortalRentComponent(RentComponentType type, BigDecimal amount) {
    }

    public record PortalDeposit(DepositType type, BigDecimal amount, LocalDate receivedDate) {
    }

    /** A lease as the tenant sees it: the current rent and the deposit, no internal fields. */
    public record PortalLease(long id, String reference, long propertyId, String propertyName, LeaseUsage usage,
            LeaseStatus status, LocalDate startDate, LocalDate endDate, List<PortalUnit> units,
            List<PortalRentComponent> rent, BigDecimal rentTotal, PortalDeposit deposit) {
    }

    /** A building of a lease's property, for damage reports in common areas. */
    public record PortalBuilding(long buildingId, String name) {
    }

    /** Activated leases in which the contact is (or was) a tenant; guarantors get no portal access (decision 91). */
    @Transactional(readOnly = true)
    public Set<Long> tenantLeaseIds(long contactId) {
        return Set.copyOf(dsl.selectDistinct(LEASE.ID).from(LEASE)
                .join(LEASE_PARTY).on(LEASE_PARTY.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_PARTY.CONTACT_ID.eq(contactId), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()),
                        LEASE.ACTIVATED_AT.isNotNull())
                .fetch(LEASE.ID));
    }

    /** The leases, newest start first; IDs not found are skipped. */
    @Transactional(readOnly = true)
    public List<PortalLease> leases(Collection<Long> ids) {
        LocalDate today = LocalDate.now(clock);
        return ids.stream().map(leases::find).flatMap(Optional::stream)
                .sorted((a, b) -> b.data().startDate().compareTo(a.data().startDate()))
                .map(lease -> toPortal(lease, today))
                .toList();
    }

    /** The buildings of the lease's property. */
    @Transactional(readOnly = true)
    public List<PortalBuilding> buildings(long leaseId) {
        return dsl.select(BUILDING.ID, BUILDING.NAME).from(BUILDING)
                .join(LEASE).on(LEASE.PROPERTY_ID.eq(BUILDING.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId))
                .orderBy(BUILDING.NAME, BUILDING.ID)
                .fetch(r -> new PortalBuilding(r.value1(), r.value2()));
    }

    /**
     * Whether the contact had a lease as tenant that lasted until {@code cutoff} or later (or has no end); used for
     * the automatic deactivation of portal accounts six months after the last relation ended (decision 89).
     */
    @Transactional(readOnly = true)
    public boolean tenantSince(long contactId, LocalDate cutoff) {
        return dsl.fetchExists(DSL.selectOne().from(LEASE).join(LEASE_PARTY).on(LEASE_PARTY.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_PARTY.CONTACT_ID.eq(contactId), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()),
                        LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(cutoff)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(cutoff))));
    }

    /** Tenants of the lease whose part in it has not ended; recipients of portal notifications. */
    @Transactional(readOnly = true)
    public Set<Long> currentTenants(long leaseId) {
        return tenants(LEASE.ID.eq(leaseId));
    }

    /**
     * Current tenants of the property's leases running today; with {@code unitId} only of leases covering the unit.
     */
    @Transactional(readOnly = true)
    public Set<Long> currentTenantsOfProperty(long propertyId, Long unitId) {
        LocalDate today = LocalDate.now(clock);
        Condition condition = LEASE.PROPERTY_ID.eq(propertyId).and(LEASE.START_DATE.le(today))
                .and(LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)));
        if (unitId != null) {
            condition = condition.and(DSL.exists(DSL.selectOne().from(LEASE_UNIT)
                    .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID), LEASE_UNIT.UNIT_ID.eq(unitId))));
        }
        return tenants(condition);
    }

    private Set<Long> tenants(Condition leaseCondition) {
        LocalDate today = LocalDate.now(clock);
        return dsl.selectDistinct(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                .join(LEASE).on(LEASE.ID.eq(LEASE_PARTY.LEASE_ID))
                .where(leaseCondition, LEASE.ACTIVATED_AT.isNotNull(), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(today)))
                .fetchSet(LEASE_PARTY.CONTACT_ID);
    }

    private PortalLease toPortal(Lease lease, LocalDate today) {
        List<LeaseUnit> units = leases.units(lease.id());
        var buildingIds = dsl.select(UNIT.ID, UNIT.BUILDING_ID).from(UNIT)
                .where(UNIT.ID.in(units.stream().map(LeaseUnit::unitId).toList()))
                .fetchMap(UNIT.ID, UNIT.BUILDING_ID);
        List<RentTerm> terms = parts.terms(lease.id());
        RentTerm current = terms.stream().filter(t -> t.validOn(today)).findFirst()
                .orElse(terms.isEmpty() ? null
                        : terms.getFirst().validFrom().isAfter(today) ? terms.getFirst() : terms.getLast());
        List<PortalRentComponent> rent = current == null ? List.of()
                : current.components().stream().map(c -> new PortalRentComponent(c.type(), c.amount())).toList();
        PortalDeposit deposit = parts.deposit(lease.id())
                .map(d -> new PortalDeposit(d.deposit().type(), d.deposit().amount(), d.deposit().receivedDate()))
                .orElse(null);
        return new PortalLease(lease.id(), lease.reference(), lease.propertyId(), lease.propertyName(),
                lease.data().usage(), lease.status(today), lease.data().startDate(), lease.data().endDate(),
                units.stream().map(u -> new PortalUnit(u.unitId(), u.name(), u.type(),
                        buildingIds.get(u.unitId()), u.buildingName(), u.areaSqm())).toList(),
                rent, current == null ? BigDecimal.ZERO : current.total(), deposit);
    }

    /** Units of the lease, for checking the place of a damage report. */
    @Transactional(readOnly = true)
    public Set<Long> unitIds(long leaseId) {
        return leases.units(leaseId).stream().map(LeaseUnit::unitId).collect(Collectors.toSet());
    }
}
