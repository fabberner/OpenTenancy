package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.accounting.StatementCalculator.CostInput;
import org.opentenancy.accounting.StatementCalculator.DatedValue;
import org.opentenancy.accounting.StatementCalculator.ExternalShareInput;
import org.opentenancy.accounting.StatementCalculator.Input;
import org.opentenancy.accounting.StatementCalculator.LeaseInput;
import org.opentenancy.accounting.StatementCalculator.Line;
import org.opentenancy.accounting.StatementCalculator.PersonsFrom;
import org.opentenancy.accounting.StatementCalculator.Result;
import org.opentenancy.accounting.StatementCalculator.Statement;
import org.opentenancy.accounting.StatementCalculator.UnitInput;
import org.opentenancy.accounting.StatementCalculator.UnitKind;
import org.opentenancy.accounting.StatementCalculator.WarningCode;
import org.opentenancy.property.Consumption;
import org.junit.jupiter.api.Test;

/**
 * Hand-calculated examples of requirement 015, based on the reference example of {@code phase-3.md}: calendar year
 * 2027 (365 days), apartments A (60 m², 2 persons), B (90 m², 3 persons) and C (50 m², 1 person, moves out on
 * 30 June: 181 days, then vacant for 184 days).
 */
class StatementCalculatorTest {

    private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 12, 31);
    private static final long TAX = 1;
    private static final long WATER = 2;
    private static final long HEATING = 4;
    private static final long CARETAKER = 14;

    private static final UnitInput A = unit(1, UnitKind.RESIDENTIAL, "60");
    private static final UnitInput B = unit(2, UnitKind.RESIDENTIAL, "90");
    private static final UnitInput C = unit(3, UnitKind.RESIDENTIAL, "50");

    private static final LeaseInput LEASE_A = lease(11, List.of(1L), "2020-01-01", null, 2, "0", true);
    private static final LeaseInput LEASE_B = lease(12, List.of(2L), "2020-01-01", null, 3, "0", true);
    /** C pays 60.00 prepayment for six months. */
    private static final LeaseInput LEASE_C = lease(13, List.of(3L), "2020-01-01", "2027-06-30", 1, "360.00", false);

    @Test
    void referenceExample() {
        Result result = calculate(List.of(A, B, C), List.of(LEASE_A, LEASE_B, LEASE_C),
                List.of(cost(TAX, AllocationKey.AREA, "1200.00"), cost(WATER, AllocationKey.PERSONS, "900.00"),
                        cost(HEATING, AllocationKey.DIRECT, "4000.00")),
                List.of(external(1, 11L, "1250.40"), external(2, 12L, "1980.10"), external(3, 13L, "402.75"),
                        external(3, null, "366.75")));

        // Property tax by area (200 m²): A 60/200, B 90/200, C 50 × 181 / (200 × 365) = 148.767… → 148.77.
        assertThat(amount(result, 11L, TAX)).isEqualByComparingTo("360.00");
        assertThat(amount(result, 12L, TAX)).isEqualByComparingTo("540.00");
        assertThat(amount(result, 13L, TAX)).isEqualByComparingTo("148.77");
        assertThat(amount(result, null, TAX)).isEqualByComparingTo("151.23");
        // Water by person-days (2,190): 730, 1,095, 181 and the vacancy with one person 184.
        assertThat(amount(result, 11L, WATER)).isEqualByComparingTo("300.00");
        assertThat(amount(result, 12L, WATER)).isEqualByComparingTo("450.00");
        assertThat(amount(result, 13L, WATER)).isEqualByComparingTo("74.38");
        assertThat(amount(result, null, WATER)).isEqualByComparingTo("75.62");
        // Heating as entered from the metering service.
        assertThat(amount(result, 13L, HEATING)).isEqualByComparingTo("402.75");

        // C: 148.77 + 74.38 + 402.75 = 625.90 − 360.00 prepayments = 265.90 additional payment.
        Statement c = statement(result, 13L);
        assertThat(c.totalCosts()).isEqualByComparingTo("625.90");
        assertThat(c.prepayments()).isEqualByComparingTo("360.00");
        assertThat(c.balance()).isEqualByComparingTo("265.90");
        assertThat(c.from()).isEqualTo(FROM);
        assertThat(c.to()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(c.proposedPrepayment()).isNull();
        Line tax = line(result, 13L, TAX);
        assertThat(tax.basis()).isEqualByComparingTo("9050");
        assertThat(tax.totalBasis()).isEqualByComparingTo("73000");
        assertThat(tax.days()).isEqualTo(181);

        // Owner: 151.23 + 75.62 + 366.75 = 593.60.
        assertThat(statement(result, null).totalCosts()).isEqualByComparingTo("593.60");
        // A continues: (360.00 + 300.00 + 1,250.40) ÷ 12 = 159.20 → 160.00.
        assertThat(statement(result, 11L).proposedPrepayment()).isEqualByComparingTo("160.00");
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void moveInInTheMiddleAndTenantsAfterEachOther() {
        // D moves into C on 1 July: no vacancy. E moves into a unit vacant until 31 March (90 days).
        LeaseInput d = lease(14, List.of(3L), "2027-07-01", null, 1, "0", true);
        UnitInput e = unit(4, UnitKind.RESIDENTIAL, "50");
        LeaseInput leaseE = lease(15, List.of(4L), "2027-04-01", null, 1, "0", true);

        // Units key, 730.00: 4 units × 365 days = 1,460 unit-days → 0.50 per unit-day.
        Result result = calculate(List.of(A, B, C, e), List.of(LEASE_A, LEASE_B, LEASE_C, d, leaseE),
                List.of(cost(TAX, AllocationKey.UNITS, "730.00")), List.of());

        assertThat(amount(result, 13L, TAX)).isEqualByComparingTo("90.50");
        assertThat(amount(result, 14L, TAX)).isEqualByComparingTo("92.00");
        assertThat(amount(result, 15L, TAX)).isEqualByComparingTo("137.50");
        assertThat(amount(result, null, TAX)).isEqualByComparingTo("45.00");
        assertThat(line(result, 15L, TAX).days()).isEqualTo(275);
    }

    @Test
    void consumptionIsSplitAtTheMoveOutAndInterpolated() {
        // C: 120 on 1 Jan, 170 on 31 Dec, no move-out reading: tenant 24.725, vacancy 25.275 (requirement 013).
        // A: 0 on 1 Jan, 50 on 31 Dec. B has no meter. Total 100 m³, 1,000.00 €.
        Map<Long, List<Consumption.Reading>> readings = Map.of(
                3L, List.of(reading("2027-01-01", "120"), reading("2027-12-31", "170")),
                1L, List.of(reading("2027-01-01", "0"), reading("2027-12-31", "50")));
        Input input = new Input(FROM, TO, List.of(A, B, C), List.of(LEASE_A, LEASE_B, LEASE_C),
                List.of(new CostInput(WATER, AllocationKey.CONSUMPTION, UnitScope.ALL, Set.of(), "COLD_WATER", null,
                        null, new BigDecimal("1000.00"), null)),
                List.of(), (unitId, type, from, to) -> Consumption.of(readings.getOrDefault(unitId, List.of()), from,
                        to));

        Result result = StatementCalculator.calculate(input);

        assertThat(amount(result, 11L, WATER)).isEqualByComparingTo("500.00");
        assertThat(amount(result, 13L, WATER)).isEqualByComparingTo("247.25");
        assertThat(amount(result, null, WATER)).isEqualByComparingTo("252.75");
        // Requirement 213: the move-out reading is 180 days from the nearest one – an error, still interpolated.
        assertThat(result.warnings()).extracting(StatementCalculator.Warning::code)
                .contains(WarningCode.READING_MISSING, WarningCode.MISSING_CONSUMPTION)
                .doesNotContain(WarningCode.ESTIMATED_CONSUMPTION);
    }

    /**
     * Requirement 213 (decisions 603, 604), the example of {@code meters.md#consumption}: water meter of C, 120.000
     * on 01.01., 170.000 on 31.12., move-out on 30.06. The nearest reading is 180 days away: one error
     * READING_MISSING (kind CHANGE, 30.06.) for the meter, no estimate warning; the value is interpolated as before,
     * 50.000 × 180 ÷ 364 = 24.725 m³. With a reading on 03.07. (3 days later) there is no error, the value of 30.06.
     * is interpolated between 01.01. and 03.07. and stays a warning ESTIMATED_CONSUMPTION.
     */
    @Test
    void missingReadingsAreErrorsBeyondSevenDays() {
        Consumption.MeterReadings year = new Consumption.MeterReadings(77L, "WZ-03", null, null,
                List.of(reading("2027-01-01", "120"), reading("2027-12-31", "170")));
        Input input = new Input(FROM, TO, List.of(C), List.of(LEASE_C),
                List.of(new CostInput(WATER, AllocationKey.CONSUMPTION, UnitScope.ALL, Set.of(), "COLD_WATER", null,
                        null, new BigDecimal("1000.00"), null)),
                List.of(), (unitId, type, from, to) -> Consumption.ofMeters(List.of(year), from, to));

        Result result = StatementCalculator.calculate(input);

        assertThat(result.warnings()).containsExactly(new StatementCalculator.Warning(WarningCode.READING_MISSING, 3L,
                null, null, Map.of("meterId", "77", "meter", "WZ-03", "date", "2027-06-30", "kind", "CHANGE")));
        // 1,000.00 × 24.725 ÷ 50.000 = 494.50 for the tenant, the vacancy the rest.
        assertThat(amount(result, 13L, WATER)).isEqualByComparingTo("494.50");
        assertThat(amount(result, null, WATER)).isEqualByComparingTo("505.50");

        Consumption.MeterReadings handover = new Consumption.MeterReadings(77L, "WZ-03", null, null,
                List.of(reading("2027-01-01", "120"), reading("2027-07-03", "145"), reading("2027-12-31", "170")));
        Result close = StatementCalculator.calculate(new Input(FROM, TO, List.of(C), List.of(LEASE_C),
                input.costs(), List.of(), (unitId, type, from, to) -> Consumption.ofMeters(List.of(handover), from,
                        to)));
        assertThat(close.warnings()).extracting(StatementCalculator.Warning::code)
                .containsOnly(WarningCode.ESTIMATED_CONSUMPTION);
    }

    /** A missing reading at the period boundaries is START or END, of a replaced meter REMOVAL and INSTALLATION. */
    @Test
    void missingReadingKinds() {
        Consumption.MeterReadings old = new Consumption.MeterReadings(1L, "OLD", null, LocalDate.of(2027, 5, 31),
                List.of(reading("2026-12-01", "10"), reading("2027-03-01", "40")));
        Consumption.MeterReadings replacement = new Consumption.MeterReadings(2L, "NEW", LocalDate.of(2027, 5, 31),
                null, List.of(reading("2027-06-20", "0"), reading("2027-11-30", "30")));
        Result result = StatementCalculator.calculate(new Input(FROM, TO, List.of(A), List.of(LEASE_A),
                List.of(new CostInput(WATER, AllocationKey.CONSUMPTION, UnitScope.ALL, Set.of(), "COLD_WATER", null,
                        null, new BigDecimal("100.00"), null)),
                List.of(), (unitId, type, from, to) -> Consumption.ofMeters(List.of(old, replacement), from, to)));

        assertThat(result.warnings()).filteredOn(w -> w.code() == WarningCode.READING_MISSING)
                .extracting(w -> w.params().get("meter") + " " + w.params().get("date") + " " + w.params().get("kind"))
                .containsExactlyInAnyOrder("OLD 2027-01-01 START", "OLD 2027-05-31 REMOVAL",
                        "NEW 2027-05-31 INSTALLATION", "NEW 2027-12-31 END");
    }

    @Test
    void coOwnershipSharesAndLabourCost() {
        UnitInput a = unit(1, UnitKind.RESIDENTIAL, "60", "300");
        UnitInput b = unit(2, UnitKind.RESIDENTIAL, "90", "450");
        UnitInput c = unit(3, UnitKind.RESIDENTIAL, "50", "250");
        // 1,000.00 of which 600.00 labour by 1,000 shares: C 250 × 181 / 1,000 / 365 = 123.97…, labour 74.38….
        Result result = calculate(List.of(a, b, c), List.of(LEASE_A, LEASE_B, LEASE_C),
                List.of(new CostInput(CARETAKER, AllocationKey.CO_OWNERSHIP_SHARE, UnitScope.ALL, Set.of(), null,
                        null, null, new BigDecimal("1000.00"), new BigDecimal("600.00"))),
                List.of());

        assertThat(amount(result, 11L, CARETAKER)).isEqualByComparingTo("300.00");
        assertThat(line(result, 11L, CARETAKER).laborCost()).isEqualByComparingTo("180.00");
        assertThat(amount(result, 13L, CARETAKER)).isEqualByComparingTo("123.97");
        assertThat(line(result, 13L, CARETAKER).laborCost()).isEqualByComparingTo("74.38");
        assertThat(amount(result, null, CARETAKER)).isEqualByComparingTo("126.03");
        assertThat(statement(result, 13L).laborCost()).isEqualByComparingTo("74.38");
    }

    @Test
    void garagesTakePartOnlyIfSelectedAndBillScopesRestrictTheUnits() {
        UnitInput garage = new UnitInput(5, UnitKind.OTHER, 1, null, List.of());
        LeaseInput leaseG = lease(16, List.of(5L), "2020-01-01", null, 0, "0", false);

        Result all = calculate(List.of(A, B, garage), List.of(LEASE_A, LEASE_B, leaseG),
                List.of(cost(TAX, AllocationKey.UNITS, "100.00")), List.of());
        assertThat(amount(all, 11L, TAX)).isEqualByComparingTo("50.00");
        assertThat(line(all, 16L, TAX)).isNull();

        Result selected = calculate(List.of(A, B, garage), List.of(LEASE_A, LEASE_B, leaseG),
                List.of(new CostInput(TAX, AllocationKey.UNITS, UnitScope.SELECTED, Set.of(1L, 5L), null, null, null,
                        new BigDecimal("100.00"), null)),
                List.of());
        assertThat(amount(selected, 16L, TAX)).isEqualByComparingTo("50.00");
        assertThat(line(selected, 12L, TAX)).isNull();

        // A bill for unit B only.
        Result scoped = calculate(List.of(A, B), List.of(LEASE_A, LEASE_B),
                List.of(new CostInput(TAX, AllocationKey.AREA, UnitScope.ALL, Set.of(), null, null, 2L,
                        new BigDecimal("80.00"), null)),
                List.of());
        assertThat(amount(scoped, 12L, TAX)).isEqualByComparingTo("80.00");
        assertThat(line(scoped, 11L, TAX)).isNull();
    }

    @Test
    void personsCountOncePerLeaseAndMissingDataIsWarned() {
        UnitInput shop = unit(6, UnitKind.COMMERCIAL, "40");
        // A rents apartment A and the shop: its 2 persons count once (730 person-days of 1,825).
        LeaseInput both = lease(11, List.of(1L, 6L), "2020-01-01", null, 2, "0", true);
        Result result = calculate(List.of(A, B, shop), List.of(both, LEASE_B),
                List.of(cost(WATER, AllocationKey.PERSONS, "1825.00")), List.of());
        assertThat(amount(result, 11L, WATER)).isEqualByComparingTo("730.00");
        assertThat(amount(result, 12L, WATER)).isEqualByComparingTo("1095.00");

        UnitInput noArea = new UnitInput(7, UnitKind.RESIDENTIAL, 1, null, List.of());
        Result missing = calculate(List.of(noArea), List.of(),
                List.of(cost(TAX, AllocationKey.AREA, "100.00"), cost(HEATING, AllocationKey.DIRECT, "50.00")),
                List.of());
        assertThat(missing.warnings()).extracting(StatementCalculator.Warning::code).containsExactly(WarningCode.MISSING_AREA,
                WarningCode.ZERO_BASIS, WarningCode.MISSING_EXTERNAL_SHARES);
        assertThat(amount(missing, null, TAX)).isEqualByComparingTo("100.00");
    }

    /**
     * Requirement 074, mixed key by hand: water 3,285.00 € by 50 % area and 50 % persons; the apartment has 72 of
     * 420 m² and 2 of 14 persons all year (730 of 5,110 person-days). Area part 1,642.50 × 72 ÷ 420 = 281.571… →
     * 281.57; persons part 1,642.50 × 730 ÷ 5,110 = 234.642… → 234.64; share 516.21.
     */
    @Test
    void mixedKeySplitsByPercentagesAndRoundsEachPart() {
        UnitInput own = unit(1, UnitKind.RESIDENTIAL, "72");
        UnitInput rest = unit(2, UnitKind.RESIDENTIAL, "348");
        LeaseInput ownLease = lease(11, List.of(1L), "2020-01-01", null, 2, "0", true);
        LeaseInput restLease = lease(12, List.of(2L), "2020-01-01", null, 12, "0", true);
        CostInput water = mixed(WATER, "3285.00", new StatementCalculator.KeyPart(AllocationKey.AREA, null,
                new BigDecimal("50")), new StatementCalculator.KeyPart(AllocationKey.PERSONS, null,
                new BigDecimal("50")));

        Result result = calculate(List.of(own, rest), List.of(ownLease, restLease), List.of(water), List.of());

        List<Line> lines = statement(result, 11L).lines();
        assertThat(lines).extracting(Line::key).containsExactly(AllocationKey.AREA, AllocationKey.PERSONS);
        assertThat(lines).extracting(Line::percent).allSatisfy(p -> assertThat(p).isEqualByComparingTo("50"));
        assertThat(lines).extracting(Line::totalAmount).allSatisfy(t -> assertThat(t).isEqualByComparingTo("1642.50"));
        assertThat(lines.get(0).amount()).isEqualByComparingTo("281.57");
        assertThat(lines.get(1).amount()).isEqualByComparingTo("234.64");
        assertThat(lines.get(1).basis()).isEqualByComparingTo("730");
        assertThat(lines.get(1).totalBasis()).isEqualByComparingTo("5110");
        assertThat(statement(result, 11L).totalCosts()).isEqualByComparingTo("516.21");
        // The other apartment: 1,360.93 + 1,407.86; both together carry the whole cost.
        assertThat(statement(result, 12L).totalCosts()).isEqualByComparingTo("2768.79");
        assertThat(result.warnings()).isEmpty();
    }

    /** The last part takes the remainder: 100.00 € by 33.33 / 33.33 / 33.34 % gives parts of 33.33, 33.33, 33.34. */
    @Test
    void mixedPartsAddUpToTheCost() {
        CostInput cost = mixed(TAX, "100.00",
                new StatementCalculator.KeyPart(AllocationKey.AREA, null, new BigDecimal("33.33")),
                new StatementCalculator.KeyPart(AllocationKey.UNITS, null, new BigDecimal("33.33")),
                new StatementCalculator.KeyPart(AllocationKey.PERSONS, null, new BigDecimal("33.34")));

        assertThat(StatementCalculator.parts(cost)).extracting(CostInput::amount)
                .containsExactly(new BigDecimal("33.33"), new BigDecimal("33.33"), new BigDecimal("33.34"));
        // Each line shows its part's cost; the shares are rounded per part and lease (here 100.01 together).
        Result result = calculate(List.of(A, B), List.of(LEASE_A, LEASE_B), List.of(cost), List.of());
        assertThat(statement(result, 11L).lines()).extracting(Line::totalAmount)
                .containsExactly(new BigDecimal("33.33"), new BigDecimal("33.33"), new BigDecimal("33.34"));
    }

    /** A part whose basis is zero (no co-ownership shares) goes to the owner with the warning, the others are split. */
    @Test
    void mixedPartWithoutBasisGoesToTheOwner() {
        CostInput cost = mixed(TAX, "1000.00",
                new StatementCalculator.KeyPart(AllocationKey.AREA, null, new BigDecimal("60")),
                new StatementCalculator.KeyPart(AllocationKey.CO_OWNERSHIP_SHARE, null, new BigDecimal("40")));

        Result result = calculate(List.of(A, B), List.of(LEASE_A, LEASE_B), List.of(cost), List.of());

        // Area part 600.00: A 60/150 = 240.00, B 90/150 = 360.00; the co-ownership part 400.00 to the owner.
        assertThat(statement(result, 11L).totalCosts()).isEqualByComparingTo("240.00");
        assertThat(statement(result, 12L).totalCosts()).isEqualByComparingTo("360.00");
        assertThat(statement(result, null).totalCosts()).isEqualByComparingTo("400.00");
        assertThat(result.warnings()).extracting(StatementCalculator.Warning::code)
                .contains(WarningCode.ZERO_BASIS, WarningCode.MISSING_CO_OWNERSHIP_SHARE);
    }

    private static CostInput mixed(long costTypeId, String amount, StatementCalculator.KeyPart... parts) {
        return new CostInput(costTypeId, AllocationKey.MIXED, UnitScope.ALL, Set.of(), null, null, null,
                new BigDecimal(amount), null, List.of(parts));
    }

    private static Result calculate(List<UnitInput> units, List<LeaseInput> leases, List<CostInput> costs,
            List<ExternalShareInput> external) {
        return StatementCalculator.calculate(new Input(FROM, TO, units, leases, costs, external,
                (unitId, type, from, to) -> new Consumption.Result(null, true)));
    }

    private static UnitInput unit(long id, UnitKind kind, String area) {
        return new UnitInput(id, kind, 1, new BigDecimal(area), List.of());
    }

    private static UnitInput unit(long id, UnitKind kind, String area, String coOwnershipShare) {
        return new UnitInput(id, kind, 1, new BigDecimal(area),
                List.of(new DatedValue(null, null, new BigDecimal(coOwnershipShare))));
    }

    private static LeaseInput lease(long id, List<Long> units, String from, String to, int persons,
            String prepayments, boolean billed) {
        LocalDate end = to == null ? null : LocalDate.parse(to);
        return new LeaseInput(id, units, LocalDate.parse(from), end,
                List.of(new PersonsFrom(LocalDate.parse(from), persons)), billed, new BigDecimal(prepayments),
                end == null);
    }

    private static CostInput cost(long costTypeId, AllocationKey key, String amount) {
        return new CostInput(costTypeId, key, UnitScope.ALL, Set.of(), null, null, null, new BigDecimal(amount),
                null);
    }

    private static ExternalShareInput external(long unitId, Long leaseId, String amount) {
        return new ExternalShareInput(HEATING, unitId, leaseId, new BigDecimal(amount), null);
    }

    private static Consumption.Reading reading(String date, String value) {
        return new Consumption.Reading(LocalDate.parse(date), new BigDecimal(value));
    }

    private static Statement statement(Result result, Long leaseId) {
        return result.statements().stream().filter(s -> java.util.Objects.equals(s.leaseId(), leaseId)).findFirst()
                .orElseThrow();
    }

    private static Line line(Result result, Long leaseId, long costTypeId) {
        List<Line> lines = new ArrayList<>(result.statements().stream()
                .filter(s -> java.util.Objects.equals(s.leaseId(), leaseId)).findFirst()
                .map(Statement::lines).orElse(List.of()));
        return lines.stream().filter(l -> l.costTypeId() == costTypeId).findFirst().orElse(null);
    }

    private static BigDecimal amount(Result result, Long leaseId, long costTypeId) {
        Line line = line(result, leaseId, costTypeId);
        return line == null ? null : line.amount();
    }
}
