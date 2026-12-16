package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.UnitRecord;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class UnitRepository {

    private final DSLContext dsl;

    UnitRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Units of all buildings of a property, sorted by building and unit name. */
    List<Unit> findByProperty(long propertyId) {
        return dsl.select(UNIT.fields()).select(APP_USER.DISPLAY_NAME)
                .from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(UNIT.SUBSIDY_END_CONFIRMED_BY))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(DSL.lower(BUILDING.NAME), BUILDING.ID, DSL.lower(UNIT.NAME), UNIT.ID)
                .fetch(UnitRepository::toUnit);
    }

    /** The unit, if it belongs to a building of the property. */
    Optional<Unit> find(long propertyId, long unitId) {
        return dsl.select(UNIT.fields()).select(APP_USER.DISPLAY_NAME)
                .from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(UNIT.SUBSIDY_END_CONFIRMED_BY))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId))
                .fetchOptional(UnitRepository::toUnit);
    }

    int countByBuilding(long buildingId) {
        return dsl.fetchCount(UNIT, UNIT.BUILDING_ID.eq(buildingId));
    }

    int countByProperty(long propertyId) {
        return dsl.fetchCount(UNIT, UNIT.BUILDING_ID.in(
                DSL.select(BUILDING.ID).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))));
    }

    long insert(UnitData data) {
        return dsl.insertInto(UNIT).set(values(data)).returning(UNIT.ID).fetchSingle(UNIT.ID);
    }

    /** False if the unit does not exist or has a different version. */
    boolean update(long unitId, int expectedVersion, UnitData data) {
        return dsl.update(UNIT).set(values(data))
                .where(UNIT.ID.eq(unitId), UNIT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long unitId, int expectedVersion) {
        return dsl.deleteFrom(UNIT).where(UNIT.ID.eq(unitId), UNIT.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** All changeable columns, including nulls (a record would skip values equal to its initial null). */
    private static Map<Field<?>, Object> values(UnitData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(UNIT.BUILDING_ID, d.buildingId());
        values.put(UNIT.TYPE, d.type().name());
        values.put(UNIT.NAME, d.name());
        values.put(UNIT.FLOOR, d.floor());
        values.put(UNIT.AREA_SQM, d.areaSqm());
        values.put(UNIT.NUMBER_OF_ROOMS, d.numberOfRooms());
        values.put(UNIT.NUMBER_OF_BATHROOMS, toShort(d.numberOfBathrooms()));
        values.put(UNIT.NUMBER_OF_BALCONIES, toShort(d.numberOfBalconies()));
        values.put(UNIT.NUMBER_OF_FLOORS, toShort(d.numberOfFloors()));
        values.put(UNIT.HAS_GARDEN, d.hasGarden());
        values.put(UNIT.HAS_KITCHEN_ROOM, d.hasKitchenRoom());
        values.put(UNIT.HAS_BUILT_IN_KITCHEN, d.hasBuiltInKitchen());
        values.put(UNIT.YEAR_OF_LAST_RENOVATION, toShort(d.yearOfLastRenovation()));
        values.put(UNIT.SUBSIDIZED_HOUSING, d.subsidizedHousing());
        values.put(UNIT.SUBSIDY_BINDING_UNTIL, d.subsidyBindingUntil());
        values.put(UNIT.DESCRIPTION, d.description());
        values.put(UNIT.HEATED_AREA_SQM, d.heatedAreaSqm());
        return values;
    }

    private static Short toShort(Integer value) {
        return value == null ? null : value.shortValue();
    }

    private static Integer toInteger(Short value) {
        return value == null ? null : value.intValue();
    }

    private static Unit toUnit(Record record) {
        UnitRecord r = record.into(UNIT);
        Unit.SubsidyEnd end = new Unit.SubsidyEnd(r.getSubsidyEndedOn(),
                r.getSubsidyEndConfirmedAt() == null ? null : r.getSubsidyEndConfirmedAt().toInstant(),
                record.get(APP_USER.DISPLAY_NAME), r.getSubsidyEndConfirmedByPortalAccount() != null,
                r.getSubsidyEndNote());
        return new Unit(r.getId(), new UnitData(r.getBuildingId(), UnitType.valueOf(r.getType()), r.getName(),
                r.getFloor(), r.getAreaSqm(), r.getNumberOfRooms(), toInteger(r.getNumberOfBathrooms()),
                toInteger(r.getNumberOfBalconies()), toInteger(r.getNumberOfFloors()), r.getHasGarden(),
                r.getHasKitchenRoom(), r.getHasBuiltInKitchen(), toInteger(r.getYearOfLastRenovation()),
                r.getSubsidizedHousing(), r.getSubsidyBindingUntil(), r.getDescription(), r.getHeatedAreaSqm()),
                r.getVersion(), end, r.getCoverDocumentId());
    }

    /** Sets or removes the cover picture of a unit of the property (requirement 049); false if there is none. */
    boolean setCover(long propertyId, long unitId, Long documentId) {
        return dsl.update(UNIT).set(UNIT.COVER_DOCUMENT_ID, documentId)
                .where(UNIT.ID.eq(unitId), UNIT.BUILDING_ID.in(
                        DSL.select(BUILDING.ID).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))))
                .execute() == 1;
    }

    /** The unit by ID with its property, for the confirmation of a subsidy end (staff and portal). */
    Optional<UnitWithProperty> findWithProperty(long unitId) {
        return dsl.select(UNIT.fields()).select(APP_USER.DISPLAY_NAME, BUILDING.PROPERTY_ID)
                .from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(UNIT.SUBSIDY_END_CONFIRMED_BY))
                .where(UNIT.ID.eq(unitId))
                .fetchOptional(r -> new UnitWithProperty(toUnit(r), r.get(BUILDING.PROPERTY_ID)));
    }

    record UnitWithProperty(Unit unit, long propertyId) {
    }

    /** "Binding ended": the unit is no longer subsidized; the end stays recorded with who confirmed it. */
    boolean endSubsidy(long unitId, int version, LocalDate endedOn, Long userId, Long portalAccountId,
            String note) {
        return dsl.update(UNIT)
                .set(UNIT.SUBSIDIZED_HOUSING, false)
                .set(UNIT.SUBSIDY_BINDING_UNTIL, (LocalDate) null)
                .set(UNIT.SUBSIDY_ENDED_ON, endedOn)
                .set(UNIT.SUBSIDY_END_CONFIRMED_AT, DSL.currentOffsetDateTime())
                .set(UNIT.SUBSIDY_END_CONFIRMED_BY, userId)
                .set(UNIT.SUBSIDY_END_CONFIRMED_BY_PORTAL_ACCOUNT, portalAccountId)
                .set(UNIT.SUBSIDY_END_NOTE, note)
                .where(UNIT.ID.eq(unitId), UNIT.VERSION.eq(version))
                .execute() == 1;
    }

    /** "Binding extended": a new end of the binding; the confirmation is recorded. */
    boolean extendSubsidy(long unitId, int version, LocalDate until, Long userId, Long portalAccountId,
            String note) {
        return dsl.update(UNIT)
                .set(UNIT.SUBSIDY_BINDING_UNTIL, until)
                .set(UNIT.SUBSIDY_ENDED_ON, (LocalDate) null)
                .set(UNIT.SUBSIDY_END_CONFIRMED_AT, DSL.currentOffsetDateTime())
                .set(UNIT.SUBSIDY_END_CONFIRMED_BY, userId)
                .set(UNIT.SUBSIDY_END_CONFIRMED_BY_PORTAL_ACCOUNT, portalAccountId)
                .set(UNIT.SUBSIDY_END_NOTE, note)
                .where(UNIT.ID.eq(unitId), UNIT.VERSION.eq(version))
                .execute() == 1;
    }
}
