package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.FUEL_STOCK;
import static org.opentenancy.jooq.Tables.HEATING_SETUP;
import static org.opentenancy.jooq.Tables.METER;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.opentenancy.accounting.HeatingCostCalculator.Fuel;
import org.opentenancy.accounting.HeatingCostCalculator.HeatingSystem;
import org.opentenancy.jooq.tables.records.HeatingSetupRecord;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Heating setups and fuel stocks of properties (requirement 028). Requires the tenant to be bound. */
@Repository
class HeatingRepository {

    /** The heating of a property from a day on. */
    record SetupRow(long id, long propertyId, LocalDate validFrom, HeatingSystem system, Fuel fuel,
            String heatingMeterType, Integer heatingPercent, Integer hotWaterPercent, Long hotWaterHeatMeterId,
            BigDecimal fuelEnergyKwhPerUnit, int version) {
    }

    record SetupData(LocalDate validFrom, HeatingSystem system, Fuel fuel, String heatingMeterType,
            Integer heatingPercent, Integer hotWaterPercent, Long hotWaterHeatMeterId,
            BigDecimal fuelEnergyKwhPerUnit) {
    }

    record Stock(long id, LocalDate date, BigDecimal quantity, int version) {
    }

    private final DSLContext dsl;

    HeatingRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The setups of the property, newest first. */
    List<SetupRow> setups(long propertyId) {
        return dsl.selectFrom(HEATING_SETUP).where(HEATING_SETUP.PROPERTY_ID.eq(propertyId))
                .orderBy(HEATING_SETUP.VALID_FROM.desc()).fetch(HeatingRepository::map);
    }

    /** The setup valid on the day (the latest one starting on or before it). */
    Optional<SetupRow> setupOn(long propertyId, LocalDate day) {
        return dsl.selectFrom(HEATING_SETUP)
                .where(HEATING_SETUP.PROPERTY_ID.eq(propertyId), HEATING_SETUP.VALID_FROM.le(day))
                .orderBy(HEATING_SETUP.VALID_FROM.desc()).limit(1).fetchOptional(HeatingRepository::map);
    }

    Optional<SetupRow> setup(long id) {
        return dsl.selectFrom(HEATING_SETUP).where(HEATING_SETUP.ID.eq(id)).fetchOptional(HeatingRepository::map);
    }

    long insertSetup(long propertyId, SetupData d) {
        return dsl.insertInto(HEATING_SETUP)
                .set(HEATING_SETUP.PROPERTY_ID, propertyId)
                .set(HEATING_SETUP.VALID_FROM, d.validFrom())
                .set(HEATING_SETUP.SYSTEM, d.system().name())
                .set(HEATING_SETUP.FUEL, d.fuel().name())
                .set(HEATING_SETUP.HEATING_METER_TYPE, d.heatingMeterType())
                .set(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT, d.heatingPercent())
                .set(HEATING_SETUP.HOT_WATER_CONSUMPTION_PERCENT, d.hotWaterPercent())
                .set(HEATING_SETUP.HOT_WATER_HEAT_METER_ID, d.hotWaterHeatMeterId())
                .set(HEATING_SETUP.FUEL_ENERGY_KWH_PER_UNIT, d.fuelEnergyKwhPerUnit())
                .returning(HEATING_SETUP.ID).fetchSingle(HEATING_SETUP.ID);
    }

    boolean updateSetup(long id, int version, SetupData d) {
        return dsl.update(HEATING_SETUP)
                .set(HEATING_SETUP.VALID_FROM, d.validFrom())
                .set(HEATING_SETUP.SYSTEM, d.system().name())
                .set(HEATING_SETUP.FUEL, d.fuel().name())
                .set(HEATING_SETUP.HEATING_METER_TYPE, d.heatingMeterType())
                .set(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT, d.heatingPercent())
                .set(HEATING_SETUP.HOT_WATER_CONSUMPTION_PERCENT, d.hotWaterPercent())
                .set(HEATING_SETUP.HOT_WATER_HEAT_METER_ID, d.hotWaterHeatMeterId())
                .set(HEATING_SETUP.FUEL_ENERGY_KWH_PER_UNIT, d.fuelEnergyKwhPerUnit())
                .where(HEATING_SETUP.ID.eq(id), HEATING_SETUP.VERSION.eq(version))
                .execute() == 1;
    }

    boolean deleteSetup(long id, int version) {
        return dsl.deleteFrom(HEATING_SETUP).where(HEATING_SETUP.ID.eq(id), HEATING_SETUP.VERSION.eq(version))
                .execute() == 1;
    }

    /** Whether the meter is a meter of a building of the property (the heat meter of the hot water preparation). */
    boolean buildingMeterOfProperty(long meterId, long propertyId) {
        return dsl.fetchExists(METER.join(BUILDING).on(BUILDING.ID.eq(METER.BUILDING_ID)),
                METER.ID.eq(meterId), BUILDING.PROPERTY_ID.eq(propertyId), METER.TYPE.eq("HEATING"));
    }

    List<Stock> stocks(long propertyId) {
        return dsl.selectFrom(FUEL_STOCK).where(FUEL_STOCK.PROPERTY_ID.eq(propertyId))
                .orderBy(FUEL_STOCK.STOCK_DATE.desc())
                .fetch(r -> new Stock(r.getId(), r.getStockDate(), r.getQuantity(), r.getVersion()));
    }

    /** The stock on one of the days, the earlier day first. */
    Optional<BigDecimal> stockOn(long propertyId, LocalDate day, LocalDate alternative) {
        return dsl.select(FUEL_STOCK.QUANTITY).from(FUEL_STOCK)
                .where(FUEL_STOCK.PROPERTY_ID.eq(propertyId), FUEL_STOCK.STOCK_DATE.in(day, alternative))
                .orderBy(FUEL_STOCK.STOCK_DATE).limit(1).fetchOptional(FUEL_STOCK.QUANTITY);
    }

    long insertStock(long propertyId, LocalDate date, BigDecimal quantity) {
        return dsl.insertInto(FUEL_STOCK)
                .set(FUEL_STOCK.PROPERTY_ID, propertyId)
                .set(FUEL_STOCK.STOCK_DATE, date)
                .set(FUEL_STOCK.QUANTITY, quantity)
                .returning(FUEL_STOCK.ID).fetchSingle(FUEL_STOCK.ID);
    }

    boolean deleteStock(long propertyId, long id, int version) {
        return dsl.deleteFrom(FUEL_STOCK).where(FUEL_STOCK.ID.eq(id), FUEL_STOCK.PROPERTY_ID.eq(propertyId),
                FUEL_STOCK.VERSION.eq(version)).execute() == 1;
    }

    private static SetupRow map(HeatingSetupRecord r) {
        return new SetupRow(r.getId(), r.getPropertyId(), r.getValidFrom(), HeatingSystem.valueOf(r.getSystem()),
                Fuel.valueOf(r.getFuel()), r.getHeatingMeterType(), r.getHeatingConsumptionPercent(),
                r.getHotWaterConsumptionPercent(), r.getHotWaterHeatMeterId(), r.getFuelEnergyKwhPerUnit(),
                r.getVersion());
    }
}
