package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.BuildingRecord;
import org.opentenancy.shared.address.Address;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class BuildingRepository {

    private final DSLContext dsl;

    BuildingRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<Building> findByProperty(long propertyId) {
        return dsl.selectFrom(BUILDING)
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(DSL.lower(BUILDING.NAME), BUILDING.ID)
                .fetch(BuildingRepository::toBuilding);
    }

    Optional<Building> find(long propertyId, long buildingId) {
        return dsl.selectFrom(BUILDING)
                .where(BUILDING.PROPERTY_ID.eq(propertyId), BUILDING.ID.eq(buildingId))
                .fetchOptional(BuildingRepository::toBuilding);
    }

    /** A building by its id alone (undo from the history, requirement 132); the organization by row-level security. */
    Optional<Building> find(long buildingId) {
        return dsl.selectFrom(BUILDING).where(BUILDING.ID.eq(buildingId)).fetchOptional(BuildingRepository::toBuilding);
    }

    int countByProperty(long propertyId) {
        return dsl.fetchCount(BUILDING, BUILDING.PROPERTY_ID.eq(propertyId));
    }

    long insert(long propertyId, BuildingData data) {
        Map<Field<?>, Object> values = values(data);
        values.put(BUILDING.PROPERTY_ID, propertyId);
        return dsl.insertInto(BUILDING).set(values).returning(BUILDING.ID).fetchSingle(BUILDING.ID);
    }

    /** False if the building does not exist or has a different version. */
    boolean update(long propertyId, long buildingId, int expectedVersion, BuildingData data) {
        return dsl.update(BUILDING).set(values(data))
                .where(BUILDING.PROPERTY_ID.eq(propertyId), BUILDING.ID.eq(buildingId),
                        BUILDING.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long propertyId, long buildingId, int expectedVersion) {
        return dsl.deleteFrom(BUILDING)
                .where(BUILDING.PROPERTY_ID.eq(propertyId), BUILDING.ID.eq(buildingId),
                        BUILDING.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** All changeable columns, including nulls (a record would skip values equal to its initial null). */
    private static Map<Field<?>, Object> values(BuildingData data) {
        Address address = data.address();
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(BUILDING.NAME, data.name());
        values.put(BUILDING.STREET, address == null ? null : address.street());
        values.put(BUILDING.HOUSE_NUMBER, address == null ? null : address.houseNumber());
        values.put(BUILDING.ADDRESS_SUPPLEMENT, address == null ? null : address.addressSupplement());
        values.put(BUILDING.ZIP_CODE, address == null ? null : address.zipCode());
        values.put(BUILDING.CITY, address == null ? null : address.city());
        values.put(BUILDING.COUNTRY_CODE, address == null ? null : address.countryCode());
        values.put(BUILDING.YEAR_OF_CONSTRUCTION, toShort(data.yearOfConstruction()));
        values.put(BUILDING.HISTORIC_PRESERVATION, data.historicPreservation());
        values.put(BUILDING.RESIDENTIAL_AREA_SQM, data.residentialAreaSqm());
        values.put(BUILDING.COMMERCIAL_AREA_SQM, data.commercialAreaSqm());
        values.put(BUILDING.NUMBER_OF_FLOORS, toShort(data.numberOfFloors()));
        values.put(BUILDING.DESCRIPTION, data.description());
        return values;
    }

    private static Short toShort(Integer value) {
        return value == null ? null : value.shortValue();
    }

    private static Building toBuilding(BuildingRecord r) {
        Address address = r.getStreet() == null ? null : new Address(r.getStreet(), r.getHouseNumber(),
                r.getAddressSupplement(), r.getZipCode(), r.getCity(), r.getCountryCode());
        return new Building(r.getId(), r.getPropertyId(), r.getName(), address,
                r.getYearOfConstruction() == null ? null : r.getYearOfConstruction().intValue(),
                r.getHistoricPreservation(), r.getResidentialAreaSqm(), r.getCommercialAreaSqm(),
                r.getNumberOfFloors() == null ? null : r.getNumberOfFloors().intValue(),
                r.getDescription(), r.getVersion());
    }
}
