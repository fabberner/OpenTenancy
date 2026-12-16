package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opentenancy.accounting.HeatingCostCalculator.Costs;
import org.opentenancy.accounting.HeatingCostCalculator.Fuel;
import org.opentenancy.accounting.HeatingCostCalculator.HeatingSystem;
import org.opentenancy.accounting.HeatingCostCalculator.Input;
import org.opentenancy.accounting.HeatingCostCalculator.Occupancy;
import org.opentenancy.accounting.HeatingCostCalculator.Result;
import org.opentenancy.accounting.HeatingCostCalculator.Setup;
import org.opentenancy.accounting.HeatingCostCalculator.Share;
import org.opentenancy.accounting.HeatingCostCalculator.UnitInput;
import org.opentenancy.accounting.HeatingCostCalculator.WarningCode;
import org.junit.jupiter.api.Test;

/**
 * Hand-calculated examples of requirement 028 (CLAUDE.md: billing logic needs them). The reference example is the one
 * of {@code docs/requirements/phase-6.md}: flats A 60 m², B 90 m², C 50 m²; 6,000.00 € costs, 30,000 kWh gas, the heat
 * meter of the hot water preparation measured 6,000 kWh (20 %); 70 % by consumption for heating and hot water.
 */
class HeatingCostCalculatorTest {

    private static final LocalDate FROM = LocalDate.of(2025, 1, 1);
    private static final LocalDate TO = LocalDate.of(2025, 12, 31);
    private static final Setup COMBINED_GAS = new Setup(HeatingSystem.COMBINED, Fuel.GAS, 70, 70);
    /** CO₂ below 12 kg/m²: the tenants bear all CO₂ costs, so the amounts are not reduced. */
    private static final Costs COSTS = new Costs(new BigDecimal("6000.00"), null, new BigDecimal("30000"),
            new BigDecimal("2000"), new BigDecimal("110.00"));

    @Test
    void referenceExample() {
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), flat(3, 50, 800, 10))));

        // Hot water 6,000 ÷ 30,000 = 20 % → 1,200.00; heating 4,800.00.
        assertThat(result.steps().hotWaterCosts()).isEqualByComparingTo("1200.00");
        assertThat(result.steps().heatingCosts()).isEqualByComparingTo("4800.00");
        // Heating: 3,360.00 ÷ 4,000 units = 0.84; 1,440.00 ÷ 200 m² = 7.20. Hot water: 840.00 ÷ 60 m³ = 14.00;
        // 360.00 ÷ 200 m² = 1.80.
        assertThat(result.steps().heatingConsumptionRate()).isEqualByComparingTo("0.84");
        assertThat(result.steps().heatingAreaRate()).isEqualByComparingTo("7.20");
        assertThat(result.steps().hotWaterConsumptionRate()).isEqualByComparingTo("14.00");
        assertThat(result.steps().hotWaterAreaRate()).isEqualByComparingTo("1.80");
        Map<Long, BigDecimal> byUnit = amounts(result);
        assertThat(byUnit.get(1L)).isEqualByComparingTo("1828.00"); // 1,008 + 432 + 280 + 108
        assertThat(byUnit.get(2L)).isEqualByComparingTo("2910.00"); // 1,680 + 648 + 420 + 162
        assertThat(byUnit.get(3L)).isEqualByComparingTo("1262.00"); // 672 + 360 + 140 + 90
        assertThat(result.warnings()).isEmpty();
        Share a = share(result, 1L, 10L);
        assertThat(a.heatingConsumptionCost()).isEqualByComparingTo("1008");
        assertThat(a.heatingAreaCost()).isEqualByComparingTo("432");
        assertThat(a.hotWaterConsumptionCost()).isEqualByComparingTo("280");
        assertThat(a.hotWaterAreaCost()).isEqualByComparingTo("108");
    }

    @Test
    void tenantChangeWithInterimReading() {
        // C1 until 30 June (500 units, 6 m³), C2 from 1 July (300 units, 4 m³). Heating area by degree days
        // (January–June 583⅓ ‰), hot water area by days (181 of 365).
        UnitInput c = new UnitInput(3, true, BigDecimal.valueOf(50), true, true, false, false, false, List.of(
                new Occupancy(31L, false, FROM, LocalDate.of(2025, 6, 30), BigDecimal.valueOf(500),
                        BigDecimal.valueOf(6)),
                new Occupancy(32L, false, LocalDate.of(2025, 7, 1), TO, BigDecimal.valueOf(300),
                        BigDecimal.valueOf(4))));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), c)));

        Share c1 = share(result, 3L, 31L);
        Share c2 = share(result, 3L, 32L);
        assertThat(c1.heatingConsumptionCost()).isEqualByComparingTo("420.00"); // 500 × 0.84
        assertThat(c1.heatingAreaCost()).isEqualByComparingTo("210.00");        // 360 × 583⅓ ‰
        assertThat(c1.hotWaterConsumptionCost()).isEqualByComparingTo("84.00"); // 6 × 14
        assertThat(c1.gross()).isEqualByComparingTo("758.63");                  // + 90 × 181/365 = 44.63
        assertThat(c2.heatingConsumptionCost()).isEqualByComparingTo("252.00");
        assertThat(c2.heatingAreaCost()).isEqualByComparingTo("150.00");
        assertThat(c2.hotWaterConsumptionCost()).isEqualByComparingTo("56.00");
        assertThat(c2.gross()).isEqualByComparingTo("503.37");                  // + 90 × 184/365 = 45.37
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void withoutInterimReadingTheUnitsConsumptionIsSplitByDegreeDaysAndDays() {
        // The interpolated readings (400/400) do not count: C's heating consumption part 672.00 by degree days
        // (392.00 / 280.00), hot water 140.00 by days (69.42 / 70.58).
        // C1 = 392 + 210 + 69.4247 + 44.6301 = 716.05; C2 = 280 + 150 + 70.5753 + 45.3699 = 545.95.
        UnitInput c = new UnitInput(3, true, BigDecimal.valueOf(50), true, true, false, false, true, List.of(
                new Occupancy(31L, false, FROM, LocalDate.of(2025, 6, 30), BigDecimal.valueOf(400),
                        BigDecimal.valueOf(5)),
                new Occupancy(32L, false, LocalDate.of(2025, 7, 1), TO, BigDecimal.valueOf(400),
                        BigDecimal.valueOf(5))));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), c)));

        assertThat(share(result, 3L, 31L).gross()).isEqualByComparingTo("716.05");
        assertThat(share(result, 3L, 32L).gross()).isEqualByComparingTo("545.95");
        assertThat(result.warnings()).extracting(HeatingCostCalculator.Warning::code).containsExactly(WarningCode.INTERIM_READING_MISSING);
    }

    @Test
    void withoutHotWaterHeatMeterTheFormulaOfParagraph9Applies() {
        // Q = 2.5 × 60 m³ × 50 K = 7,500 kWh = 25 % of 30,000 → hot water 1,500.00, heating 4,500.00.
        // A: 0.7875 × 1,200 + 6.75 × 60 + 17.50 × 20 + 2.25 × 60 = 945 + 405 + 350 + 135 = 1,835.00
        // B: 1,575 + 607.50 + 525 + 202.50 = 2,910.00; C: 630 + 337.50 + 175 + 112.50 = 1,255.00
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS, null,
                List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), flat(3, 50, 800, 10))));

        assertThat(result.steps().formula()).isTrue();
        assertThat(result.steps().hotWaterEnergyKwh()).isEqualByComparingTo("7500");
        assertThat(result.steps().hotWaterCosts()).isEqualByComparingTo("1500.00");
        Map<Long, BigDecimal> byUnit = amounts(result);
        assertThat(byUnit.get(1L)).isEqualByComparingTo("1835.00");
        assertThat(byUnit.get(2L)).isEqualByComparingTo("2910.00");
        assertThat(byUnit.get(3L)).isEqualByComparingTo("1255.00");
        assertThat(result.warnings()).extracting(HeatingCostCalculator.Warning::code).containsExactly(WarningCode.HOT_WATER_FORMULA);
    }

    @Test
    void withoutHotWaterVolumeTheFormulaUses32KilowattHoursPerSquareMetre() {
        // 32 kWh × 200 m² = 6,400 kWh of 32,000 kWh = 20 % → 1,200.00 hot water as in the reference example.
        UnitInput a = new UnitInput(1, true, BigDecimal.valueOf(60), true, false, false, false, false,
                List.of(new Occupancy(10L, false, FROM, TO, BigDecimal.valueOf(1200), null)));
        UnitInput b = new UnitInput(2, true, BigDecimal.valueOf(140), true, false, false, false, false,
                List.of(new Occupancy(20L, false, FROM, TO, BigDecimal.valueOf(2800), null)));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS,
                new Costs(new BigDecimal("6000.00"), null, new BigDecimal("32000"), null, null), null, List.of(a, b)));

        assertThat(result.steps().hotWaterEnergyKwh()).isEqualByComparingTo("6400");
        assertThat(result.steps().hotWaterCosts()).isEqualByComparingTo("1200.00");
        // Without hot water meters the hot water costs are allocated by area only: A 1,200 × 60/200 = 360.00.
        // Heating: A 3,360 × 1,200/4,000 + 1,440 × 60/200 = 1,008 + 432; total A 1,800.00, B 4,200.00.
        Map<Long, BigDecimal> byUnit = amounts(result);
        assertThat(byUnit.get(1L)).isEqualByComparingTo("1800.00");
        assertThat(byUnit.get(2L)).isEqualByComparingTo("4200.00");
    }

    @Test
    void estimatesOverTwentyFivePercentOfTheAreaSwitchToAllocationByArea() {
        // B's allocator readings were estimated: 90 of 200 m² = 45 % → heating 4,800.00 by area (24.00 €/m²):
        // A 1,440 + 388 hot water = 1,828.00; B 2,160 + 582 = 2,742.00; C 1,200 + 230 = 1,430.00.
        UnitInput b = new UnitInput(2, true, BigDecimal.valueOf(90), true, true, true, false, false,
                List.of(new Occupancy(20L, false, FROM, TO, BigDecimal.valueOf(2000), BigDecimal.valueOf(30))));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), b, flat(3, 50, 800, 10))));

        assertThat(result.steps().heatingByAreaOnly()).isTrue();
        assertThat(result.steps().hotWaterByAreaOnly()).isFalse();
        Map<Long, BigDecimal> byUnit = amounts(result);
        assertThat(byUnit.get(1L)).isEqualByComparingTo("1828.00");
        assertThat(byUnit.get(2L)).isEqualByComparingTo("2742.00");
        assertThat(byUnit.get(3L)).isEqualByComparingTo("1430.00");
        assertThat(result.warnings()).extracting(HeatingCostCalculator.Warning::code)
                .containsExactly(WarningCode.ESTIMATES_OVER_25_PERCENT);
    }

    @Test
    void estimatesOfAtMostTwentyFivePercentCountLikeReadings() {
        // C (50 of 200 m² = exactly 25 %) estimated: the reference result stays.
        UnitInput c = new UnitInput(3, true, BigDecimal.valueOf(50), true, true, true, true, false,
                List.of(new Occupancy(30L, false, FROM, TO, BigDecimal.valueOf(800), BigDecimal.valueOf(10))));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, COSTS,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), c)));

        assertThat(amounts(result).get(3L)).isEqualByComparingTo("1262.00");
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void co2CostsAreSplitByTheTenStepModel() {
        // 6,030 kg CO₂ ÷ 200 m² = 30.15 kg/m² → step 27–32: tenant 60 %, landlord 40 %. CO₂ costs 331.65 €.
        // A: 1,828.00 × 331.65 ÷ 6,000 = 101.0427 → landlord 40.4171 → 40.42; A pays 1,787.58.
        // B: 2,910.00 × 331.65 ÷ 6,000 = 160.8503 → 64.34 → 2,845.66.
        // C (commercial lease, 50 %): 1,262.00 × 331.65 ÷ 6,000 = 69.7571 → 34.88 → 1,227.12.
        UnitInput c = new UnitInput(3, true, BigDecimal.valueOf(50), true, true, false, false, false,
                List.of(new Occupancy(30L, true, FROM, TO, BigDecimal.valueOf(800), BigDecimal.valueOf(10))));
        Costs costs = new Costs(new BigDecimal("6000.00"), null, new BigDecimal("30000"), new BigDecimal("6030"),
                new BigDecimal("331.65"));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, costs,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), c)));

        assertThat(result.steps().co2KgPerSqm()).isEqualByComparingTo("30.15");
        assertThat(result.steps().co2TenantPercent()).isEqualTo(60);
        Share a = share(result, 1L, 10L);
        assertThat(a.co2Costs()).isEqualByComparingTo("101.04");
        assertThat(a.landlordShare()).isEqualByComparingTo("40.42");
        assertThat(a.amount()).isEqualByComparingTo("1787.58");
        assertThat(share(result, 2L, 20L).amount()).isEqualByComparingTo("2845.66");
        Share commercial = share(result, 3L, 30L);
        assertThat(commercial.co2TenantPercent()).isEqualTo(50);
        assertThat(commercial.landlordShare()).isEqualByComparingTo("34.88");
        assertThat(commercial.amount()).isEqualByComparingTo("1227.12");
    }

    @Test
    void outsideGermanyCo2CostsAreNotSplit() {
        // Requirement 064, decision 201: the same building in Austria – no CO2KostAufG, the tenants keep the gross
        // amounts of the example above (A 1,828.00, B 2,910.00, C 1,262.00).
        UnitInput c = new UnitInput(3, true, BigDecimal.valueOf(50), true, true, false, false, false,
                List.of(new Occupancy(30L, true, FROM, TO, BigDecimal.valueOf(800), BigDecimal.valueOf(10))));
        Costs costs = new Costs(new BigDecimal("6000.00"), null, new BigDecimal("30000"), new BigDecimal("6030"),
                new BigDecimal("331.65"));
        Setup austria = new Setup(HeatingSystem.COMBINED, Fuel.GAS, 70, 70, false);
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO, austria, costs,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), c)));

        assertThat(result.steps().co2TenantPercent()).isNull();
        assertThat(share(result, 1L, 10L).landlordShare()).isEqualByComparingTo("0.00");
        assertThat(share(result, 1L, 10L).amount()).isEqualByComparingTo("1828.00");
        assertThat(share(result, 2L, 20L).amount()).isEqualByComparingTo("2910.00");
        assertThat(share(result, 3L, 30L).amount()).isEqualByComparingTo("1262.00");
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void tenStepsOfTheCo2Model() {
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("11.99"))).isEqualTo(100);
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("12"))).isEqualTo(90);
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("22"))).isEqualTo(70);
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("36.99"))).isEqualTo(50);
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("51.99"))).isEqualTo(20);
        assertThat(HeatingCostCalculator.tenantPercent(new BigDecimal("52"))).isEqualTo(5);
    }

    @Test
    void missingCo2FiguresOfGasAreReportedAndNotSplit() {
        Costs withoutCo2 = new Costs(new BigDecimal("6000.00"), null, new BigDecimal("30000"), null, null);
        Result gas = HeatingCostCalculator.calculate(new Input(FROM, TO, COMBINED_GAS, withoutCo2,
                new BigDecimal("6000"), List.of(flat(1, 60, 1200, 20), flat(2, 90, 2000, 30), flat(3, 50, 800, 10))));

        assertThat(gas.warnings()).extracting(HeatingCostCalculator.Warning::code).containsExactly(WarningCode.CO2_MISSING);
        assertThat(share(gas, 1L, 10L).landlordShare()).isEqualByComparingTo("0");
        assertThat(share(gas, 1L, 10L).amount()).isEqualByComparingTo("1828.00");
        // Electricity (heat pump) has no CO₂ split at all.
        Result electricity = HeatingCostCalculator.calculate(new Input(FROM, TO,
                new Setup(HeatingSystem.COMBINED, Fuel.ELECTRICITY, 70, 70), withoutCo2, new BigDecimal("6000"),
                List.of(flat(1, 60, 1200, 20))));
        assertThat(electricity.warnings()).isEmpty();
    }

    @Test
    void vacancyAndLaborCostsAndHeatingOnly() {
        // Heating only, 70 %: B vacant from 1 July. Labour cost 600.00 follows the amounts.
        // Heating 6,000: consumption 4,200 ÷ 4,000 = 1.05; area 1,800 ÷ 200 = 9.00.
        // B: consumption 2,000 × 1.05 = 2,100 (B1 1,200 units: 1,260; vacant 800: 840); area 810 by degree days:
        // B1 472.50 (583⅓ ‰), vacancy 337.50. B1 = 1,732.50, labour 1,732.50 × 600 / 6,000 = 173.25.
        UnitInput b = new UnitInput(2, true, BigDecimal.valueOf(90), true, false, false, false, false, List.of(
                new Occupancy(21L, false, FROM, LocalDate.of(2025, 6, 30), BigDecimal.valueOf(1200), null),
                new Occupancy(null, false, LocalDate.of(2025, 7, 1), TO, BigDecimal.valueOf(800), null)));
        UnitInput a = new UnitInput(1, true, BigDecimal.valueOf(110), true, false, false, false, false,
                List.of(new Occupancy(10L, false, FROM, TO, BigDecimal.valueOf(2000), null)));
        Result result = HeatingCostCalculator.calculate(new Input(FROM, TO,
                new Setup(HeatingSystem.HEATING, Fuel.DISTRICT_HEATING, 70, 0),
                new Costs(new BigDecimal("6000.00"), new BigDecimal("600.00"), null, null, null), null, List.of(a, b)));

        Share b1 = share(result, 2L, 21L);
        assertThat(b1.gross()).isEqualByComparingTo("1732.50");
        assertThat(b1.laborCost()).isEqualByComparingTo("173.25");
        Share vacancy = share(result, 2L, null);
        assertThat(vacancy.gross()).isEqualByComparingTo("1177.50"); // 840 + 337.50
        assertThat(share(result, 1L, 10L).gross()).isEqualByComparingTo("3090.00"); // 2,100 + 990
        assertThat(result.warnings()).isEmpty();
    }

    private static UnitInput flat(long id, int area, int units, int m3) {
        return new UnitInput(id, true, BigDecimal.valueOf(area), true, true, false, false, false, List.of(
                new Occupancy(id * 10, false, FROM, TO, BigDecimal.valueOf(units), BigDecimal.valueOf(m3))));
    }

    private static Map<Long, BigDecimal> amounts(Result result) {
        return result.shares().stream().collect(Collectors.groupingBy(Share::unitId,
                Collectors.reducing(BigDecimal.ZERO, Share::gross, BigDecimal::add)));
    }

    private static Share share(Result result, long unitId, Long leaseId) {
        return result.shares().stream()
                .filter(s -> s.unitId() == unitId && java.util.Objects.equals(s.leaseId(), leaseId))
                .findFirst().orElseThrow();
    }
}
