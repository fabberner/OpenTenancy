package org.opentenancy.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Depreciation and spread maintenance with the examples of requirement 071, calculated by hand. */
class DepreciationTest {

    private static final Depreciation.Data LINDENHOF = new Depreciation.Data(LocalDate.parse("2015-07-01"),
            new BigDecimal("450000.00"), new BigDecimal("90000.00"), 1965, null, null);

    @Test
    void basisAndSuggestedRate() {
        // 450,000.00 − 90,000.00 land = 360,000.00; completed 1965: 2 % = 7,200.00 a year.
        assertThat(Depreciation.basis(LINDENHOF)).isEqualByComparingTo("360000.00");
        assertThat(Depreciation.ofYear(LINDENHOF, 2026, BigDecimal.ZERO)).isEqualByComparingTo("7200.00");
        assertThat(Depreciation.suggestedRate(1924)).isEqualByComparingTo("2.5");
        assertThat(Depreciation.suggestedRate(2023)).isEqualByComparingTo("3.0");
    }

    @Test
    void yearOfAcquisitionByMonths() {
        Depreciation.Data bought = new Depreciation.Data(LocalDate.parse("2026-04-15"), new BigDecimal("450000.00"),
                new BigDecimal("90000.00"), 1965, null, null);

        // April to December: 9 months; 360,000.00 × 2 % × 9 ÷ 12 = 5,400.00; nothing in 2025.
        assertThat(Depreciation.ofYear(bought, 2026, BigDecimal.ZERO)).isEqualByComparingTo("5400.00");
        assertThat(Depreciation.ofYear(bought, 2025, BigDecimal.ZERO)).isEqualByComparingTo("0.00");
    }

    @Test
    void modernizationAndOwnRate() {
        Depreciation.Data own = new Depreciation.Data(LocalDate.parse("2015-07-01"), new BigDecimal("450000.00"),
                new BigDecimal("90000.00"), 1965, new BigDecimal("2.5"), new BigDecimal("300000.00"));

        // (300,000.00 + 20,000.00 modernization) × 2.5 % = 8,000.00.
        assertThat(Depreciation.ofYear(own, 2026, new BigDecimal("20000.00"))).isEqualByComparingTo("8000.00");
    }

    /**
     * Monthly shares of a co-owner (requirement 213, decision 601): a month counts if a share was held on at least one
     * of its days, with the highest share of the month.
     */
    @Test
    void monthsShareOfACoOwner() {
        // 1/2 until 14 April (transfer on the 15th): January to April, 4 × 1/2 = 2.
        List<Depreciation.Holding> seller = List.of(new Depreciation.Holding(1, 2, LocalDate.parse("2015-03-01"),
                LocalDate.parse("2026-04-14")));
        assertThat(Depreciation.monthsShare(seller, 2026, LocalDate.parse("2015-03-01"))).isEqualByComparingTo("2");
        // The buyer from 15 April: April to December, 9 × 1/2 = 4.5 (the month of the transfer counts for both).
        List<Depreciation.Holding> buyer = List.of(new Depreciation.Holding(1, 2, LocalDate.parse("2026-04-15"),
                null));
        assertThat(Depreciation.monthsShare(buyer, 2026, null)).isEqualByComparingTo("4.5");
        // Transfer on 1 July: the seller's last day is 30 June, 6 × 1/2 = 3; the buyer 6 × 1/2 = 3, no overlap.
        assertThat(Depreciation.monthsShare(List.of(new Depreciation.Holding(1, 2, null,
                LocalDate.parse("2026-06-30"))), 2026, null)).isEqualByComparingTo("3");
        assertThat(Depreciation.monthsShare(List.of(new Depreciation.Holding(1, 2, LocalDate.parse("2026-07-01"),
                null)), 2026, null)).isEqualByComparingTo("3");
        // Share raised from 1/4 to 3/4 on 10 March: January and February 1/4, March to December 3/4 (highest of
        // March): 2 × 0.25 + 10 × 0.75 = 8.
        List<Depreciation.Holding> raised = List.of(
                new Depreciation.Holding(1, 4, null, LocalDate.parse("2026-03-09")),
                new Depreciation.Holding(3, 4, LocalDate.parse("2026-03-10"), null));
        assertThat(Depreciation.monthsShare(raised, 2026, null)).isEqualByComparingTo("8");
        // Year of acquisition 15.04.2026: April to December count, 9 × 1 = 9; 7,200.00 × 9 ÷ 12 = 5,400.00.
        List<Depreciation.Holding> whole = List.of(new Depreciation.Holding(1, 1, null, null));
        BigDecimal months = Depreciation.monthsShare(whole, 2026, LocalDate.parse("2026-04-15"));
        assertThat(months).isEqualByComparingTo("9");
        assertThat(Depreciation.ofOwner(new BigDecimal("7200"), months)).isEqualByComparingTo("5400.00");
        // 400.00 × 2 ÷ 12 = 66.666… → 66.67; 1/3 for 12 months: 7,200.00 × 4 ÷ 12 = 2,400.00.
        assertThat(Depreciation.ofOwner(new BigDecimal("400"), new BigDecimal("2"))).isEqualByComparingTo("66.67");
        assertThat(Depreciation.ofOwner(new BigDecimal("7200"), Depreciation.monthsShare(List.of(
                new Depreciation.Holding(1, 3, null, null)), 2026, null))).isEqualByComparingTo("2400.00");
    }

    @Test
    void maintenanceSpreadOverThreeYears() {
        // 4,500.00 over 3 years from 2026: 1,500.00 each; 1,000.00 over 3 years: 333.33, 333.33, 333.34.
        assertThat(Depreciation.spreadPart(new BigDecimal("4500.00"), 2026, 3, 2027)).isEqualByComparingTo("1500.00");
        assertThat(Depreciation.spreadPart(new BigDecimal("4500.00"), 2026, 3, 2029)).isEqualByComparingTo("0.00");
        assertThat(Depreciation.spreadPart(new BigDecimal("1000.00"), 2026, 3, 2026)).isEqualByComparingTo("333.33");
        assertThat(Depreciation.spreadPart(new BigDecimal("1000.00"), 2026, 3, 2028)).isEqualByComparingTo("333.34");
        assertThat(Depreciation.spreadPart(new BigDecimal("800.00"), 2026, null, 2026)).isEqualByComparingTo("800.00");
    }
}
