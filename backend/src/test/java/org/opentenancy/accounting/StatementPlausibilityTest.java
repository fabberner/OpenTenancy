package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.StatementPlausibility.BillFact;
import org.opentenancy.accounting.StatementPlausibility.Input;
import org.opentenancy.accounting.StatementPlausibility.LeaseResult;
import org.opentenancy.accounting.StatementPlausibility.PersonsGap;
import org.opentenancy.accounting.StatementPlausibility.Settings;
import org.opentenancy.accounting.StatementPlausibility.UnitConsumption;
import org.opentenancy.accounting.StatementRepository.StoredWarning;
import org.junit.jupiter.api.Test;

/** The plausibility checks of requirement 076 at their boundaries (hand-made examples). */
class StatementPlausibilityTest {

    private static final long WATER = 2;
    private static final long GARDEN = 10;
    private static final Settings DEFAULTS = Settings.DEFAULTS;

    @Test
    void costChangeWarnsAboveTwentyFivePercent() {
        // 1,825.00 → 2,281.25 is exactly + 25.0 %: no warning; 2,281.26 warns.
        assertThat(codes(check(costs("2281.25"), costs("1825.00")))).doesNotContain(
                StatementPlausibility.COST_CHANGE);
        List<StoredWarning> warnings = check(costs("2281.26"), costs("1825.00"));
        assertThat(codes(warnings)).contains(StatementPlausibility.COST_CHANGE);
        // The acceptance example: 2,410.00 against 1,825.00 is + 32.1 %.
        StoredWarning water = check(costs("2410.00"), costs("1825.00")).getFirst();
        assertThat(water.params()).containsEntry("amount", "2410.00").containsEntry("previous", "1825.00")
                .containsEntry("percent", "32.1");
        assertThat(water.costTypeId()).isEqualTo(WATER);
        assertThat(water.subject()).isEqualTo("COST_CHANGE:2");
        assertThat(water.group()).isEqualTo(StatementPlausibility.GROUP);
    }

    @Test
    void aCostTypeWithoutBillsThisYearIsMissing() {
        List<StoredWarning> warnings = check(costs("1825.00"), Map.of(WATER, new BigDecimal("1825.00"), GARDEN,
                new BigDecimal("840.00")));
        assertThat(warnings).singleElement().satisfies(w -> {
            assertThat(w.code()).isEqualTo(StatementPlausibility.COST_MISSING);
            assertThat(w.costTypeId()).isEqualTo(GARDEN);
            assertThat(w.params()).containsEntry("previous", "840.00");
        });
    }

    @Test
    void withoutPreviousRunChecksOneTwoAndFourAreSkippedWithANote() {
        List<StoredWarning> warnings = StatementPlausibility.check(new Input(costs("9999.00"), null, List.of(),
                List.of(new LeaseResult(7, true, true, new BigDecimal("1000"), new BigDecimal("1000"))), Map.of(),
                List.of(), List.of()), DEFAULTS);
        assertThat(codes(warnings)).containsExactly(StatementPlausibility.NO_PREVIOUS);
    }

    @Test
    void duplicateBillsWithinSevenDays() {
        LocalDate day = LocalDate.of(2026, 3, 1);
        BillFact first = new BillFact(1, WATER, 50L, null, day, new BigDecimal("420.00"));
        assertThat(duplicates(first, new BillFact(2, WATER, 50L, null, day.plusDays(7), new BigDecimal("420.00"))))
                .singleElement().satisfies(w -> assertThat(w.billIds()).containsExactly(1L, 2L));
        assertThat(duplicates(first, new BillFact(2, WATER, 50L, null, day.plusDays(8), new BigDecimal("420.00"))))
                .isEmpty();
        // Another vendor or another amount: no duplicate; the same invoice number of the vendor is one.
        assertThat(duplicates(first, new BillFact(2, WATER, 51L, null, day, new BigDecimal("420.00")))).isEmpty();
        assertThat(duplicates(new BillFact(1, WATER, 50L, "R-1", day, new BigDecimal("420.00")),
                new BillFact(2, WATER, 50L, "r-1 ", day.plusDays(60), new BigDecimal("99.00")))).hasSize(1);
    }

    @Test
    void leaseChangeOnlyForWholeYears() {
        // 1,000.00 → 1,300.00 is exactly + 30 %: no warning; 1,300.01 warns; a part year is skipped.
        assertThat(leaseCodes(new LeaseResult(7, true, true, new BigDecimal("1300.00"), new BigDecimal("1300.00"))))
                .doesNotContain(StatementPlausibility.LEASE_CHANGE);
        assertThat(leaseCodes(new LeaseResult(7, true, true, new BigDecimal("1300.01"), new BigDecimal("1300.00"))))
                .contains(StatementPlausibility.LEASE_CHANGE);
        assertThat(leaseCodes(new LeaseResult(7, false, true, new BigDecimal("2000.00"), new BigDecimal("2000.00"))))
                .doesNotContain(StatementPlausibility.LEASE_CHANGE);
    }

    @Test
    void prepaymentsBelowSeventyOrAboveOneHundredThirtyPercent() {
        // Costs 1,000.00: prepayments 700.00 (70.0 %) and 1,300.00 are fine, 699.00 (69.9 %) and 1,301.00 warn.
        assertThat(coverage("700.00")).isEmpty();
        assertThat(coverage("1300.00")).isEmpty();
        assertThat(coverage("699.00")).singleElement()
                .satisfies(w -> assertThat(w.params()).containsEntry("percent", "69.9"));
        assertThat(coverage("1301.00")).hasSize(1);
    }

    @Test
    void consumptionOutliersAgainstTheAverage() {
        // Per m²: 1, 1 and 4 → average 2; factor 2.0 is no outlier, 0.5 neither. With 1, 1, 1, 5: average 2,
        // factor 2.5 warns.
        List<UnitConsumption> exact = List.of(unit(1, "50", "50"), unit(2, "50", "50"), unit(3, "50", "200"));
        assertThat(consumption(exact)).isEmpty();
        List<UnitConsumption> high = List.of(unit(1, "50", "50"), unit(2, "50", "50"), unit(3, "50", "50"),
                unit(4, "50", "250"));
        assertThat(consumption(high)).singleElement().satisfies(w -> {
            assertThat(w.unitId()).isEqualTo(4L);
            assertThat(w.params()).containsEntry("factor", "2.50").containsEntry("meterType", "COLD_WATER");
        });
        // Below 0.3: 0.4, 2, 2 and 2 per m² → average 1.6, factor 0.25 warns.
        assertThat(consumption(List.of(unit(1, "100", "40"), unit(2, "50", "100"), unit(3, "50", "100"),
                unit(4, "50", "100")))).singleElement().satisfies(w -> assertThat(w.unitId()).isEqualTo(1L));
    }

    @Test
    void personsMissingAndSwitchedOffChecks() {
        Input input = new Input(costs("1825.00"), costs("1825.00"), List.of(), List.of(), Map.of(), List.of(),
                List.of(new PersonsGap(3, 7)));
        assertThat(StatementPlausibility.check(input, DEFAULTS)).singleElement()
                .satisfies(w -> assertThat(w.code()).isEqualTo(StatementPlausibility.PERSONS_MISSING));
        Settings off = new Settings(BigDecimal.valueOf(25), BigDecimal.valueOf(30), BigDecimal.valueOf(70),
                BigDecimal.valueOf(130), new BigDecimal("2.0"), new BigDecimal("0.3"), 7, BigDecimal.valueOf(3), true,
                true, true, true, true, true, false);
        assertThat(StatementPlausibility.check(input, off)).isEmpty();
        // A changed threshold: + 10 % warns with 5 %.
        Settings strict = new Settings(BigDecimal.valueOf(5), BigDecimal.valueOf(30), BigDecimal.valueOf(70),
                BigDecimal.valueOf(130), new BigDecimal("2.0"), new BigDecimal("0.3"), 7, BigDecimal.valueOf(3), true,
                true, true, true, true, true, true);
        assertThat(codes(StatementPlausibility.check(new Input(costs("2007.50"), costs("1825.00"), List.of(),
                List.of(), Map.of(), List.of(), List.of()), strict))).containsExactly(StatementPlausibility.COST_CHANGE);
    }

    private static List<StoredWarning> check(Map<Long, BigDecimal> costs, Map<Long, BigDecimal> previous) {
        return StatementPlausibility.check(new Input(costs, previous, List.of(), List.of(), Map.of(), List.of(),
                List.of()), DEFAULTS);
    }

    private static List<StoredWarning> duplicates(BillFact a, BillFact b) {
        return StatementPlausibility.check(new Input(Map.of(), Map.of(), List.of(a, b), List.of(), Map.of(),
                List.of(), List.of()), DEFAULTS);
    }

    private static List<String> leaseCodes(LeaseResult lease) {
        return codes(StatementPlausibility.check(new Input(Map.of(), Map.of(), List.of(), List.of(lease),
                Map.of(7L, new BigDecimal("1000.00")), List.of(), List.of()), DEFAULTS));
    }

    private static List<StoredWarning> coverage(String prepayments) {
        return StatementPlausibility.check(new Input(Map.of(), null, List.of(), List.of(new LeaseResult(7, true, true,
                new BigDecimal("1000.00"), new BigDecimal(prepayments))), Map.of(), List.of(), List.of()), DEFAULTS)
                .stream().filter(w -> w.code().equals(StatementPlausibility.PREPAYMENT_COVERAGE)).toList();
    }

    private static List<StoredWarning> consumption(List<UnitConsumption> units) {
        return StatementPlausibility.check(new Input(Map.of(), Map.of(), List.of(), List.of(), Map.of(), units,
                List.of()), DEFAULTS);
    }

    private static UnitConsumption unit(long id, String area, String consumption) {
        return new UnitConsumption(id, "COLD_WATER", new BigDecimal(area), new BigDecimal(consumption));
    }

    private static Map<Long, BigDecimal> costs(String water) {
        return Map.of(WATER, new BigDecimal(water));
    }

    private static List<String> codes(List<StoredWarning> warnings) {
        return warnings.stream().map(StoredWarning::code).toList();
    }
}
