package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vacancy today for the dashboard (requirement 021): apartments and commercial units without an activated lease
 * covering today; other units (parking, garages, cellars) are counted separately and not in the rate. The lost rent
 * is the base rent of the last term of the unit's last lease. Units of WEG communities count only once let.
 */
@Component
public class VacancyQuery {

    private static final List<String> RENTED_SPACE = List.of("APARTMENT", "COMMERCIAL");

    private final DSLContext dsl;
    private final Clock clock;

    VacancyQuery(DSLContext dsl, Clock clock) {
        this.dsl = dsl;
        this.clock = clock;
    }

    /** A vacant unit; {@code lostBaseRent} is empty if it was never let. */
    public record VacantUnit(long unitId, String unitName, String type, long propertyId, String propertyName,
            BigDecimal areaSqm, BigDecimal lostBaseRent) {
    }

    public record Vacancy(int residentialUnits, int commercialUnits, int otherUnits, BigDecimal totalArea,
            List<VacantUnit> vacant) {

        public long residentialVacant() {
            return vacant.stream().filter(u -> "APARTMENT".equals(u.type())).count();
        }

        public long commercialVacant() {
            return vacant.stream().filter(u -> "COMMERCIAL".equals(u.type())).count();
        }

        public long otherVacant() {
            return vacant.stream().filter(u -> !RENTED_SPACE.contains(u.type())).count();
        }

        /** Vacant area of apartments and commercial units. */
        public BigDecimal vacantArea() {
            return vacant.stream().filter(u -> RENTED_SPACE.contains(u.type()) && u.areaSqm() != null)
                    .map(VacantUnit::areaSqm).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** Lost base rent per month of apartments and commercial units. */
        public BigDecimal lostBaseRent() {
            return vacant.stream().filter(u -> RENTED_SPACE.contains(u.type()) && u.lostBaseRent() != null)
                    .map(VacantUnit::lostBaseRent).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    @Transactional(readOnly = true)
    public Vacancy today(Long propertyId) {
        LocalDate today = LocalDate.now(clock);
        Condition ofProperty = propertyId == null ? DSL.noCondition() : BUILDING.PROPERTY_ID.eq(propertyId);
        // Units of a WEG community count only if the management lets them for their owner (requirement 029).
        Condition rental = DSL.notExists(DSL.selectOne().from(COMMUNITY).where(COMMUNITY.PROPERTY_ID.eq(PROPERTY.ID)))
                .or(DSL.exists(DSL.selectOne().from(LEASE_UNIT).where(LEASE_UNIT.UNIT_ID.eq(UNIT.ID))));
        Condition active = PROPERTY.ARCHIVED_AT.isNull().and(ofProperty).and(rental);
        Condition let = DSL.exists(DSL.selectOne().from(LEASE_UNIT).join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE_UNIT.UNIT_ID.eq(UNIT.ID), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(today),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today))));
        // Base rent of the last term of the unit's last activated lease that started before today.
        var lastLease = DSL.select(LEASE.ID).from(LEASE_UNIT).join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE_UNIT.UNIT_ID.eq(UNIT.ID), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(today))
                .orderBy(LEASE.START_DATE.desc(), LEASE.ID.desc()).limit(1);
        var lastTerm = DSL.select(RENT_TERM.ID).from(RENT_TERM).where(RENT_TERM.LEASE_ID.eq(lastLease))
                .orderBy(RENT_TERM.VALID_FROM.desc(), RENT_TERM.ID.desc()).limit(1);
        Field<BigDecimal> lostRent = DSL.field(DSL.select(DSL.sum(RENT_COMPONENT.AMOUNT)).from(RENT_COMPONENT)
                .where(RENT_COMPONENT.RENT_TERM_ID.eq(lastTerm), RENT_COMPONENT.TYPE.eq("BASE_RENT")))
                .as("lost_rent");

        List<VacantUnit> vacant = new ArrayList<>(dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, PROPERTY.ID,
                        PROPERTY.NAME, UNIT.AREA_SQM, lostRent)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(active, DSL.not(let))
                .orderBy(PROPERTY.NAME, UNIT.NAME)
                .fetch(r -> new VacantUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7())));
        var counts = dsl.select(
                        DSL.count().filterWhere(UNIT.TYPE.eq("APARTMENT")),
                        DSL.count().filterWhere(UNIT.TYPE.eq("COMMERCIAL")),
                        DSL.count().filterWhere(UNIT.TYPE.notIn(RENTED_SPACE)),
                        DSL.coalesce(DSL.sum(UNIT.AREA_SQM).filterWhere(UNIT.TYPE.in(RENTED_SPACE)),
                                BigDecimal.ZERO))
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(active).fetchSingle();
        return new Vacancy(counts.value1(), counts.value2(), counts.value3(), counts.value4(), vacant);
    }
}
