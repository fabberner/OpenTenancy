package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.INSPECTION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.opentenancy.jooq.tables.Building;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Building components (requirement 017). Requires the tenant to be bound (row-level security). */
@Repository
class ComponentRepository {

    private static final Building UNIT_BUILDING = BUILDING.as("unit_building");
    private static final Field<Long> PROPERTY_OF = DSL.coalesce(BUILDING.PROPERTY_ID, UNIT_BUILDING.PROPERTY_ID);
    private static final Field<Long> PROPERTY_ID = PROPERTY_OF.as("component_property_id");
    private static final Field<String> PLACE = DSL.coalesce(UNIT.NAME, BUILDING.NAME).as("component_place");
    /** The next due date of the component's inspections (requirement 175), as the task generator computes it. */
    private static final Field<LocalDate> NEXT_INSPECTION = DSL.field(DSL.select(DSL.min(DSL.field(
            "coalesce({0} + make_interval(months => {1}), {2}::date)", LocalDate.class, INSPECTION.LAST_DATE,
            INSPECTION.INTERVAL_MONTHS, INSPECTION.CREATED_AT))).from(INSPECTION)
            .where(INSPECTION.COMPONENT_ID.eq(COMPONENT.ID))).as("next_inspection");
    private static final Field<Integer> INSPECTIONS = DSL.field(DSL.selectCount().from(INSPECTION)
            .where(INSPECTION.COMPONENT_ID.eq(COMPONENT.ID))).as("inspection_count");

    private final DSLContext dsl;

    ComponentRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record ComponentView(long id, long propertyId, Long buildingId, Long unitId, String place, ComponentType type,
            String name, String location, Integer yearOfInstallation, LocalDate nextInspection, int inspections,
            LocalDate warrantyUntil, String description, int version) {
    }

    /** Maintenance is planned as inspections of the component (requirement 175). */
    record ComponentData(Long buildingId, Long unitId, ComponentType type, String name, String location,
            Integer yearOfInstallation, LocalDate warrantyUntil, String description) {
    }

    List<ComponentView> list(long propertyId) {
        return select().where(PROPERTY_OF.eq(propertyId))
                .orderBy(BUILDING.NAME.asc().nullsLast(), UNIT.NAME.asc().nullsFirst(), COMPONENT.NAME, COMPONENT.ID)
                .fetch(ComponentRepository::toView);
    }

    Optional<ComponentView> find(long id) {
        return select().where(COMPONENT.ID.eq(id)).fetchOptional(ComponentRepository::toView);
    }

    long insert(ComponentData d) {
        return dsl.insertInto(COMPONENT)
                .set(COMPONENT.BUILDING_ID, d.buildingId())
                .set(COMPONENT.UNIT_ID, d.unitId())
                .set(COMPONENT.TYPE, d.type().name())
                .set(COMPONENT.NAME, d.name())
                .set(COMPONENT.LOCATION, d.location())
                .set(COMPONENT.YEAR_OF_INSTALLATION, d.yearOfInstallation())
                .set(COMPONENT.WARRANTY_UNTIL, d.warrantyUntil())
                .set(COMPONENT.DESCRIPTION, d.description())
                .returning(COMPONENT.ID).fetchSingle(COMPONENT.ID);
    }

    boolean update(long id, int expectedVersion, ComponentData d) {
        return dsl.update(COMPONENT)
                .set(COMPONENT.BUILDING_ID, d.buildingId())
                .set(COMPONENT.UNIT_ID, d.unitId())
                .set(COMPONENT.TYPE, d.type().name())
                .set(COMPONENT.NAME, d.name())
                .set(COMPONENT.LOCATION, d.location())
                .set(COMPONENT.YEAR_OF_INSTALLATION, d.yearOfInstallation())
                .set(COMPONENT.WARRANTY_UNTIL, d.warrantyUntil())
                .set(COMPONENT.DESCRIPTION, d.description())
                .where(COMPONENT.ID.eq(id), COMPONENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(COMPONENT).where(COMPONENT.ID.eq(id), COMPONENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    /** The property of a unit, for tasks of a unit. */
    Optional<Long> propertyOfUnit(long unitId) {
        return dsl.select(BUILDING.PROPERTY_ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId)).fetchOptional(Record1::value1);
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(COMPONENT.fields()).select(PROPERTY_ID, PLACE, NEXT_INSPECTION, INSPECTIONS)
                .from(COMPONENT)
                .leftJoin(BUILDING).on(BUILDING.ID.eq(COMPONENT.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(COMPONENT.UNIT_ID))
                .leftJoin(UNIT_BUILDING).on(UNIT_BUILDING.ID.eq(UNIT.BUILDING_ID));
    }

    private static ComponentView toView(Record r) {
        return new ComponentView(r.get(COMPONENT.ID), r.get(PROPERTY_ID), r.get(COMPONENT.BUILDING_ID),
                r.get(COMPONENT.UNIT_ID), r.get(PLACE), ComponentType.valueOf(r.get(COMPONENT.TYPE)),
                r.get(COMPONENT.NAME), r.get(COMPONENT.LOCATION), r.get(COMPONENT.YEAR_OF_INSTALLATION),
                r.get(NEXT_INSPECTION), r.get(INSPECTIONS), r.get(COMPONENT.WARRANTY_UNTIL), r.get(COMPONENT.DESCRIPTION), r.get(COMPONENT.VERSION));
    }
}
