package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Ownerships of a portal user's contact (requirements 027 and 032). Requires the tenant to be bound. */
@Component
public class PortalOwnershipQuery {

    private final DSLContext dsl;

    PortalOwnershipQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /**
     * Whether the contact owned (a share of) a property or unit until {@code cutoff} or later, or still owns it; used
     * for the automatic deactivation of portal accounts (decision 89).
     */
    @Transactional(readOnly = true)
    public boolean ownerSince(long contactId, LocalDate cutoff) {
        return dsl.fetchExists(OWNERSHIP, OWNERSHIP.OWNER_CONTACT_ID.eq(contactId),
                OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(cutoff)));
    }

    /** Whether the contact owns or owned (a share of) a property or unit. */
    @Transactional(readOnly = true)
    public boolean hasOwnership(long contactId) {
        return dsl.fetchExists(OWNERSHIP, OWNERSHIP.OWNER_CONTACT_ID.eq(contactId));
    }

    /** A property or unit (share) the contact owns or owned, with the period. */
    public record PortalOwnership(long propertyId, String propertyName, Long unitId, String unitName, int numerator,
            int denominator, LocalDate validFrom, LocalDate validTo) {
    }

    /** All ownerships of the contact, current first (requirement 032). */
    @Transactional(readOnly = true)
    public List<PortalOwnership> ownerships(long contactId) {
        return dsl.select(OWNERSHIP.PROPERTY_ID, PROPERTY.NAME, OWNERSHIP.UNIT_ID, UNIT.NAME,
                        OWNERSHIP.SHARE_NUMERATOR, OWNERSHIP.SHARE_DENOMINATOR, OWNERSHIP.VALID_FROM,
                        OWNERSHIP.VALID_TO)
                .from(OWNERSHIP).join(PROPERTY).on(PROPERTY.ID.eq(OWNERSHIP.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(OWNERSHIP.UNIT_ID))
                .where(OWNERSHIP.OWNER_CONTACT_ID.eq(contactId))
                .orderBy(OWNERSHIP.VALID_TO.desc().nullsFirst(), PROPERTY.NAME, UNIT.NAME)
                .fetch(r -> new PortalOwnership(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8()));
    }

    /** Master data of a unit for the owner portal (requirement 058); no tenant data. */
    public record PortalUnit(long unitId, long propertyId, String propertyName, String buildingName, String name,
            String type, String floor, java.math.BigDecimal areaSqm, java.math.BigDecimal numberOfRooms) {
    }

    @Transactional(readOnly = true)
    public java.util.Optional<PortalUnit> unit(long unitId) {
        return dsl.select(UNIT.ID, BUILDING.PROPERTY_ID, PROPERTY.NAME, BUILDING.NAME, UNIT.NAME, UNIT.TYPE,
                        UNIT.FLOOR, UNIT.AREA_SQM, UNIT.NUMBER_OF_ROOMS)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(UNIT.ID.eq(unitId))
                .fetchOptional(r -> new PortalUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8(), r.value9()));
    }

    /** Units of a property, for owners of the whole property (requirement 058). */
    @Transactional(readOnly = true)
    public List<PortalUnit> unitsOfProperty(long propertyId) {
        return dsl.select(UNIT.ID, BUILDING.PROPERTY_ID, PROPERTY.NAME, BUILDING.NAME, UNIT.NAME, UNIT.TYPE,
                        UNIT.FLOOR, UNIT.AREA_SQM, UNIT.NUMBER_OF_ROOMS)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(org.jooq.impl.DSL.lower(UNIT.NAME), UNIT.ID)
                .fetch(r -> new PortalUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8(), r.value9()));
    }

    /** A unit of the owner whose subsidy binding has passed and waits for confirmation (requirement 048). */
    public record PendingSubsidyEnd(long unitId, String unitName, String propertyName, LocalDate bindingUntil,
            int version) {
    }

    /**
     * The units the contact owns today – the unit itself or the whole property – whose subsidy binding ended
     * before {@code today} without confirmation (decision 143).
     */
    @Transactional(readOnly = true)
    public List<PendingSubsidyEnd> pendingSubsidyEnds(long contactId, LocalDate today) {
        return dsl.selectDistinct(UNIT.ID, UNIT.NAME, PROPERTY.NAME, UNIT.SUBSIDY_BINDING_UNTIL, UNIT.VERSION)
                .from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .join(OWNERSHIP).on(OWNERSHIP.PROPERTY_ID.eq(PROPERTY.ID)
                        .and(OWNERSHIP.UNIT_ID.eq(UNIT.ID).or(OWNERSHIP.UNIT_ID.isNull())))
                .where(OWNERSHIP.OWNER_CONTACT_ID.eq(contactId),
                        OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(today)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(today)),
                        UNIT.SUBSIDIZED_HOUSING.isTrue(), UNIT.SUBSIDY_BINDING_UNTIL.lt(today))
                .orderBy(PROPERTY.NAME, UNIT.NAME)
                .fetch(r -> new PendingSubsidyEnd(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    /** The current owners of a unit (directly or of the whole property), e.g. to inform them. */
    @Transactional(readOnly = true)
    public List<Long> currentOwners(long unitId, LocalDate today) {
        return dsl.selectDistinct(OWNERSHIP.OWNER_CONTACT_ID)
                .from(OWNERSHIP)
                .join(BUILDING).on(BUILDING.PROPERTY_ID.eq(OWNERSHIP.PROPERTY_ID))
                .join(UNIT).on(UNIT.BUILDING_ID.eq(BUILDING.ID))
                .where(UNIT.ID.eq(unitId), OWNERSHIP.UNIT_ID.eq(unitId).or(OWNERSHIP.UNIT_ID.isNull()),
                        OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(today)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(today)))
                .fetch(OWNERSHIP.OWNER_CONTACT_ID);
    }

    /** The current owners of the property: of the whole property or of one of its units (requirement 092). */
    @Transactional(readOnly = true)
    public Set<Long> currentOwnersOfProperty(long propertyId, LocalDate today) {
        return dsl.selectDistinct(OWNERSHIP.OWNER_CONTACT_ID)
                .from(OWNERSHIP)
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId),
                        OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(today)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(today)))
                .fetchSet(OWNERSHIP.OWNER_CONTACT_ID);
    }
}
