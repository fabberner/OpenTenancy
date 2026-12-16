package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.METER;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.List;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Dates of meters and units other modules watch, e.g. for generated tasks (requirement 017). */
@Component
public class PropertyDeadlineQuery {

    private final DSLContext dsl;

    PropertyDeadlineQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A meter in use with its calibration date (decision 50). */
    public record Calibration(long meterId, String officialId, long propertyId, Long unitId,
            LocalDate calibratedUntil) {
    }

    /** A unit with the end of its subsidy binding. */
    public record SubsidyBinding(long unitId, String unitName, long propertyId, LocalDate bindingUntil) {
    }

    @Transactional(readOnly = true)
    public List<Calibration> calibrations() {
        var unitBuilding = BUILDING.as("unit_building");
        return dsl.select(METER.ID, METER.OFFICIAL_ID, DSL.coalesce(BUILDING.PROPERTY_ID, unitBuilding.PROPERTY_ID),
                        METER.UNIT_ID, METER.CALIBRATED_UNTIL)
                .from(METER)
                .leftJoin(BUILDING).on(BUILDING.ID.eq(METER.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(METER.UNIT_ID))
                .leftJoin(unitBuilding).on(unitBuilding.ID.eq(UNIT.BUILDING_ID))
                .where(METER.REMOVED_DATE.isNull(), METER.CALIBRATED_UNTIL.isNotNull())
                .orderBy(METER.ID)
                .fetch(r -> new Calibration(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    @Transactional(readOnly = true)
    public List<SubsidyBinding> subsidyBindings() {
        return dsl.select(UNIT.ID, UNIT.NAME, BUILDING.PROPERTY_ID, UNIT.SUBSIDY_BINDING_UNTIL)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.SUBSIDY_BINDING_UNTIL.isNotNull(), UNIT.SUBSIDIZED_HOUSING.isTrue())
                .orderBy(UNIT.ID)
                .fetch(r -> new SubsidyBinding(r.value1(), r.value2(), r.value3(), r.value4()));
    }
}
