package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Heating and hot water costs per HeizkostenV (requirement 028, decisions 96–102). Pure: everything comes in as
 * {@link Input}.
 *
 * <ol>
 * <li>Combined systems split the costs by the energy for hot water (§ 9 (2)): the heat meter of the hot water
 * preparation, otherwise 2.5 kWh/(m³·K) × hot water m³ × 50 K, or 32 kWh per m² heated area without volume.</li>
 * <li>Heating and hot water costs are each split into a consumption part (50–70 %, by allocator units or kWh, resp.
 * hot water m³) and an area part (by heated area, § 7 (1), § 8 (1)); if estimated readings (§ 9a) cover more than
 * 25 % of the heated area, that part is allocated by area only.</li>
 * <li>Within a unit, occupants share the consumption by their readings and the area part of heating by degree days,
 * of hot water by days (§ 9b); without interim reading the consumption part is split the same way.</li>
 * <li>Each occupant's amount is rounded HALF_UP to cents; vacancy goes to the owner.</li>
 * <li>The CO₂ costs of gas, oil and pellets are split by the ten-step model (CO2KostAufG): the landlord's share is
 * deducted from the tenant's amount; commercial leases 50 %.</li>
 * </ol>
 */
final class HeatingCostCalculator {

    private static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** § 9 (2): 2.5 kWh/(m³·K) × (60 °C − 10 °C). */
    private static final BigDecimal KWH_PER_M3 = new BigDecimal("125");
    /** § 9 (2): energy for hot water per m² heated area if the volume is not known. */
    private static final BigDecimal KWH_PER_SQM = BigDecimal.valueOf(32);
    private static final BigDecimal ESTIMATE_LIMIT = new BigDecimal("0.25");
    /** CO2KostAufG: the upper bounds (kg CO₂ per m² and year) of the steps and the tenant's share in percent. */
    private static final int[][] CO2_STEPS = {{12, 100}, {17, 90}, {22, 80}, {27, 70}, {32, 60}, {37, 50}, {42, 40},
        {47, 30}, {52, 20}};
    private static final int CO2_TENANT_ABOVE = 5;
    private static final int CO2_TENANT_COMMERCIAL = 50;

    private HeatingCostCalculator() {
    }

    public enum HeatingSystem {
        HEATING,
        HOT_WATER,
        COMBINED
    }

    public enum Fuel {
        GAS,
        OIL,
        PELLETS,
        ELECTRICITY,
        DISTRICT_HEATING;

        /** Fuels whose CO₂ costs are split between tenant and landlord (CO2KostAufG). */
        boolean co2Split() {
            return this == GAS || this == OIL || this == PELLETS;
        }
    }

    /** {@code legalRules}: the estimate rule of § 9a (2) and the CO₂ split apply (Germany, {@link HeatingCostLaw}). */
    record Setup(HeatingSystem system, Fuel fuel, int heatingPercent, int hotWaterPercent, boolean legalRules) {

        /** A setup of a property in Germany. */
        Setup(HeatingSystem system, Fuel fuel, int heatingPercent, int hotWaterPercent) {
            this(system, fuel, heatingPercent, hotWaterPercent, true);
        }
    }

    /**
     * The costs of the period: all bills with the key HEATING_COSTS (fuel of oil and pellets already valued from the
     * stock); the energy of the consumed fuel in kWh and its CO₂ emissions and costs, as far as known.
     */
    record Costs(BigDecimal total, BigDecimal laborCost, BigDecimal fuelEnergyKwh, BigDecimal co2Kg,
            BigDecimal co2Costs) {
    }

    /**
     * A part of a unit's period with one occupant ({@code leaseId} null: vacant), with its consumption; the
     * consumption values are {@code null} if the unit has no such meter.
     */
    record Occupancy(Long leaseId, boolean commercial, LocalDate from, LocalDate to, BigDecimal heating,
            BigDecimal hotWater) {
    }

    /**
     * A unit with heated area and occupancies. {@code heatingEstimated}/{@code hotWaterEstimated}: readings of the unit
     * were estimated by hand (§ 9a); {@code interimMissing}: no interim reading at a change of occupant.
     */
    record UnitInput(long unitId, boolean residential, BigDecimal heatedArea, boolean hasHeatingMeter,
            boolean hasHotWaterMeter, boolean heatingEstimated, boolean hotWaterEstimated, boolean interimMissing,
            List<Occupancy> occupancies) {

        UnitInput {
            occupancies = List.copyOf(occupancies);
        }

        BigDecimal heating() {
            return sum(occupancies.stream().map(Occupancy::heating).toList());
        }

        BigDecimal hotWater() {
            return sum(occupancies.stream().map(Occupancy::hotWater).toList());
        }
    }

    /** {@code hotWaterHeatMeterKwh}: reading of the heat meter of the hot water preparation, null without one. */
    record Input(LocalDate from, LocalDate to, Setup setup, Costs costs, BigDecimal hotWaterHeatMeterKwh,
            List<UnitInput> units) {

        Input {
            units = List.copyOf(units);
        }
    }

    enum WarningCode {
        /** No heat meter for the hot water: energy by the formula of § 9 (2). */
        HOT_WATER_FORMULA,
        /** The energy of the fuel is unknown, so a combined system cannot be split; all costs count as heating. */
        FUEL_ENERGY_MISSING,
        /** No interim reading at a change of occupant: the unit's consumption is split by degree days or days. */
        INTERIM_READING_MISSING,
        /** Estimated readings cover more than 25 % of the heated area: allocation by area only (§ 9a (2)). */
        ESTIMATES_OVER_25_PERCENT,
        /** No CO₂ emissions on the fuel bills: the CO₂ costs are not split. */
        CO2_MISSING,
        /** A unit without heating meter takes part by area only (the tenant may cut 15 %, § 12). */
        UNIT_WITHOUT_HEATING_METER,
        /** A unit without heated area. */
        MISSING_AREA
    }

    record Warning(WarningCode code, Long unitId) {
    }

    /** The intermediate values shown in the check tab. */
    record Steps(BigDecimal totalCosts, BigDecimal fuelEnergyKwh, BigDecimal hotWaterEnergyKwh, boolean formula,
            BigDecimal hotWaterShare, BigDecimal heatingCosts, BigDecimal hotWaterCosts, BigDecimal heatedArea,
            BigDecimal heatingUnits, BigDecimal hotWaterM3, BigDecimal heatingConsumptionRate,
            BigDecimal heatingAreaRate, BigDecimal hotWaterConsumptionRate, BigDecimal hotWaterAreaRate,
            boolean heatingByAreaOnly, boolean hotWaterByAreaOnly, BigDecimal co2KgPerSqm, Integer co2TenantPercent) {
    }

    /**
     * The share of one occupant of one unit, unrounded parts with the rounded {@code gross}; {@code co2Costs} is the
     * part of the CO₂ costs in it and {@code landlordShare} what the landlord bears of them (rounded).
     */
    record Share(long unitId, Long leaseId, LocalDate from, LocalDate to, BigDecimal area, BigDecimal heatingUnits,
            BigDecimal hotWaterM3, BigDecimal heatingConsumptionCost, BigDecimal heatingAreaCost,
            BigDecimal hotWaterConsumptionCost, BigDecimal hotWaterAreaCost, BigDecimal unrounded, BigDecimal gross,
            BigDecimal co2Costs, Integer co2TenantPercent, BigDecimal landlordShare, BigDecimal laborCost) {

        /** What the occupant pays: the gross share minus the landlord's CO₂ share. */
        BigDecimal amount() {
            return gross.subtract(landlordShare);
        }
    }

    record Result(Steps steps, List<Share> shares, List<Warning> warnings) {
    }

    static Result calculate(Input input) {
        List<Warning> warnings = new ArrayList<>();
        Setup setup = input.setup();
        Costs costs = input.costs();
        List<UnitInput> units = input.units();
        BigDecimal area = BigDecimal.ZERO;
        for (UnitInput unit : units) {
            if (unit.heatedArea() == null || unit.heatedArea().signum() <= 0) {
                warnings.add(new Warning(WarningCode.MISSING_AREA, unit.unitId()));
            } else {
                area = area.add(unit.heatedArea());
            }
        }

        // 1. Energy split of combined systems (§ 9 (2)).
        BigDecimal hotWaterM3 = sum(units.stream().filter(UnitInput::hasHotWaterMeter).map(UnitInput::hotWater)
                .toList());
        BigDecimal hotWaterEnergy = null;
        boolean formula = false;
        BigDecimal hotWaterShare = switch (setup.system()) {
            case HEATING -> BigDecimal.ZERO;
            case HOT_WATER -> BigDecimal.ONE;
            case COMBINED -> null;
        };
        if (hotWaterShare == null) {
            if (input.hotWaterHeatMeterKwh() != null) {
                hotWaterEnergy = input.hotWaterHeatMeterKwh();
            } else {
                formula = true;
                warnings.add(new Warning(WarningCode.HOT_WATER_FORMULA, null));
                hotWaterEnergy = hotWaterM3.signum() > 0 ? hotWaterM3.multiply(KWH_PER_M3)
                        : area.multiply(KWH_PER_SQM);
            }
            if (costs.fuelEnergyKwh() == null || costs.fuelEnergyKwh().signum() <= 0) {
                warnings.add(new Warning(WarningCode.FUEL_ENERGY_MISSING, null));
                hotWaterShare = BigDecimal.ZERO;
            } else {
                hotWaterShare = hotWaterEnergy.divide(costs.fuelEnergyKwh(), PRECISION).min(BigDecimal.ONE);
            }
        }
        BigDecimal hotWaterCosts = costs.total().multiply(hotWaterShare, PRECISION);
        BigDecimal heatingCosts = costs.total().subtract(hotWaterCosts);

        // 2. Consumption and area parts; § 9a (2) by area only if estimates cover more than 25 %.
        boolean heatingAreaOnly = setup.legalRules() && estimatedShare(units, area, true);
        boolean hotWaterAreaOnly = setup.legalRules() && estimatedShare(units, area, false);
        if ((heatingAreaOnly && heatingCosts.signum() > 0) || (hotWaterAreaOnly && hotWaterCosts.signum() > 0)) {
            warnings.add(new Warning(WarningCode.ESTIMATES_OVER_25_PERCENT, null));
        }
        BigDecimal heatingUnits = sum(units.stream().filter(UnitInput::hasHeatingMeter).map(UnitInput::heating)
                .toList());
        if (heatingCosts.signum() > 0) {
            units.stream().filter(u -> !u.hasHeatingMeter())
                    .forEach(u -> warnings.add(new Warning(WarningCode.UNIT_WITHOUT_HEATING_METER, u.unitId())));
        }
        Rates heating = rates(heatingCosts, heatingAreaOnly ? 0 : setup.heatingPercent(), heatingUnits, area);
        Rates hotWater = rates(hotWaterCosts, hotWaterAreaOnly ? 0 : setup.hotWaterPercent(), hotWaterM3, area);

        // 5. CO₂ step of the building.
        Integer tenantPercent = null;
        BigDecimal kgPerSqm = null;
        if (setup.legalRules() && setup.fuel().co2Split()) {
            if (costs.co2Kg() == null || costs.co2Kg().signum() <= 0 || costs.co2Costs() == null) {
                warnings.add(new Warning(WarningCode.CO2_MISSING, null));
            } else {
                BigDecimal livingArea = sum(units.stream().filter(UnitInput::residential).map(UnitInput::heatedArea)
                        .toList());
                if (livingArea.signum() > 0) {
                    long days = PeriodShare.days(input.from(), input.to());
                    BigDecimal yearDays = BigDecimal.valueOf(input.from().isLeapYear() ? 366 : 365);
                    kgPerSqm = costs.co2Kg().multiply(yearDays).divide(BigDecimal.valueOf(days), PRECISION)
                            .divide(livingArea, PRECISION);
                    tenantPercent = tenantPercent(kgPerSqm);
                }
            }
        }

        // 3., 4. Per unit and occupant.
        List<Share> shares = new ArrayList<>();
        for (UnitInput unit : units) {
            shares.addAll(unitShares(input, unit, heating, hotWater, heatingAreaOnly, hotWaterAreaOnly,
                    tenantPercent, warnings));
        }
        Steps steps = new Steps(scale(costs.total()), costs.fuelEnergyKwh(), hotWaterEnergy, formula,
                hotWaterShare.setScale(6, RoundingMode.HALF_UP), scale(heatingCosts), scale(hotWaterCosts),
                area, heatingUnits, hotWaterM3, heating.consumption(), heating.area(), hotWater.consumption(),
                hotWater.area(), heatingAreaOnly, hotWaterAreaOnly,
                kgPerSqm == null ? null : kgPerSqm.setScale(2, RoundingMode.HALF_UP), tenantPercent);
        return new Result(steps, shares, warnings.stream().distinct().toList());
    }

    /** Cost per unit of consumption and per m²; the consumption part is zero without consumption. */
    private record Rates(BigDecimal consumption, BigDecimal area) {
    }

    private static Rates rates(BigDecimal costs, int consumptionPercent, BigDecimal consumption, BigDecimal area) {
        BigDecimal consumptionPart = consumption.signum() > 0
                ? costs.multiply(BigDecimal.valueOf(consumptionPercent)).divide(HUNDRED, PRECISION)
                : BigDecimal.ZERO;
        BigDecimal areaPart = costs.subtract(consumptionPart);
        return new Rates(consumption.signum() > 0 ? consumptionPart.divide(consumption, PRECISION) : BigDecimal.ZERO,
                area.signum() > 0 ? areaPart.divide(area, PRECISION) : BigDecimal.ZERO);
    }

    private static List<Share> unitShares(Input input, UnitInput unit, Rates heating, Rates hotWater,
            boolean heatingAreaOnly, boolean hotWaterAreaOnly, Integer tenantPercent, List<Warning> warnings) {
        BigDecimal area = unit.heatedArea() == null ? BigDecimal.ZERO : unit.heatedArea();
        BigDecimal heatingConsumption = heatingAreaOnly || !unit.hasHeatingMeter() ? BigDecimal.ZERO
                : unit.heating().multiply(heating.consumption(), PRECISION);
        BigDecimal hotWaterConsumption = hotWaterAreaOnly || !unit.hasHotWaterMeter() ? BigDecimal.ZERO
                : unit.hotWater().multiply(hotWater.consumption(), PRECISION);
        BigDecimal heatingArea = area.multiply(heating.area(), PRECISION);
        BigDecimal hotWaterArea = area.multiply(hotWater.area(), PRECISION);
        boolean byReadings = !unit.interimMissing();
        if (unit.interimMissing() && unit.occupancies().size() > 1) {
            warnings.add(new Warning(WarningCode.INTERIM_READING_MISSING, unit.unitId()));
        }
        BigDecimal degreeDays = DegreeDays.share(input.from(), input.to());
        BigDecimal days = BigDecimal.valueOf(PeriodShare.days(input.from(), input.to()));
        Costs costs = input.costs();
        List<Share> shares = new ArrayList<>();
        for (Occupancy occupancy : unit.occupancies()) {
            BigDecimal dd = DegreeDays.share(occupancy.from(), occupancy.to()).divide(degreeDays, PRECISION);
            BigDecimal dayShare = BigDecimal.valueOf(PeriodShare.days(occupancy.from(), occupancy.to()))
                    .divide(days, PRECISION);
            BigDecimal ownHeating = zeroIfNull(occupancy.heating());
            BigDecimal ownHotWater = zeroIfNull(occupancy.hotWater());
            BigDecimal hc = byReadings ? ownHeating.multiply(heating.consumption(), PRECISION)
                    : heatingConsumption.multiply(dd, PRECISION);
            if (heatingAreaOnly || !unit.hasHeatingMeter()) {
                hc = BigDecimal.ZERO;
            }
            BigDecimal wc = byReadings ? ownHotWater.multiply(hotWater.consumption(), PRECISION)
                    : hotWaterConsumption.multiply(dayShare, PRECISION);
            if (hotWaterAreaOnly || !unit.hasHotWaterMeter()) {
                wc = BigDecimal.ZERO;
            }
            BigDecimal ha = heatingArea.multiply(dd, PRECISION);
            BigDecimal wa = hotWaterArea.multiply(dayShare, PRECISION);
            BigDecimal unrounded = hc.add(ha).add(wc).add(wa);
            BigDecimal gross = scale(unrounded);
            BigDecimal co2 = BigDecimal.ZERO.setScale(2);
            BigDecimal landlord = BigDecimal.ZERO.setScale(2);
            Integer percent = null;
            if (occupancy.leaseId() != null && tenantPercent != null && costs.total().signum() > 0) {
                percent = occupancy.commercial() ? CO2_TENANT_COMMERCIAL : tenantPercent;
                BigDecimal co2Share = unrounded.multiply(costs.co2Costs(), PRECISION)
                        .divide(costs.total(), PRECISION);
                co2 = scale(co2Share);
                landlord = scale(co2Share.multiply(BigDecimal.valueOf(100L - percent)).divide(HUNDRED, PRECISION));
            }
            BigDecimal labor = costs.total().signum() > 0 && costs.laborCost() != null
                    ? scale(unrounded.multiply(costs.laborCost(), PRECISION).divide(costs.total(), PRECISION))
                    : BigDecimal.ZERO.setScale(2);
            shares.add(new Share(unit.unitId(), occupancy.leaseId(), occupancy.from(), occupancy.to(), area,
                    occupancy.heating(), occupancy.hotWater(), hc, ha, wc, wa, unrounded, gross, co2, percent,
                    landlord, labor));
        }
        return shares;
    }

    /** Whether units with estimated readings cover more than 25 % of the heated area (§ 9a (2)). */
    private static boolean estimatedShare(List<UnitInput> units, BigDecimal area, boolean heating) {
        if (area.signum() <= 0) {
            return false;
        }
        BigDecimal estimated = sum(units.stream()
                .filter(u -> heating ? u.heatingEstimated() : u.hotWaterEstimated())
                .map(UnitInput::heatedArea).toList());
        return estimated.divide(area, PRECISION).compareTo(ESTIMATE_LIMIT) > 0;
    }

    /** The tenant's share of the CO₂ costs in percent by the ten-step model. */
    static int tenantPercent(BigDecimal kgPerSqmAndYear) {
        for (int[] step : CO2_STEPS) {
            if (kgPerSqmAndYear.compareTo(BigDecimal.valueOf(step[0])) < 0) {
                return step[1];
            }
        }
        return CO2_TENANT_ABOVE;
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().map(HeatingCostCalculator::zeroIfNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
