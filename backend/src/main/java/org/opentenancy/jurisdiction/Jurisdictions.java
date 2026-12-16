package org.opentenancy.jurisdiction;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The jurisdiction of a property and of what belongs to it (units, leases), read from the country of the property
 * address under row-level security. Unknown records count as {@link Jurisdiction#DE}, so a missing record never
 * switches German rules off; the callers check existence themselves.
 */
@Service
@Transactional(readOnly = true)
public class Jurisdictions {

    private final DSLContext dsl;

    Jurisdictions(DSLContext dsl) {
        this.dsl = dsl;
    }

    public Jurisdiction ofProperty(long propertyId) {
        return of(dsl.select(PROPERTY.COUNTRY_CODE).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchOne());
    }

    public Jurisdiction ofUnit(long unitId) {
        return of(dsl.select(PROPERTY.COUNTRY_CODE).from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(UNIT.ID.eq(unitId)).fetchOne());
    }

    public Jurisdiction ofLease(long leaseId) {
        return of(dsl.select(PROPERTY.COUNTRY_CODE).from(LEASE)
                .join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId)).fetchOne());
    }

    private static Jurisdiction of(org.jooq.Record1<String> country) {
        return country == null ? Jurisdiction.DE : Jurisdiction.of(country.value1());
    }
}
