package org.opentenancy.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Splitting bills over years by their service period (requirement 068, decision 225). */
class YearSplitTest {

    @Test
    void servicePeriodOverTwoYearsIsSplitByDays() {
        // 1.7.2025–30.6.2026 = 365 days, of them 184 in 2025: 1,200.00 × 184 ÷ 365 = 604.93; the rest 595.07.
        Map<Integer, BigDecimal> parts = YearSplit.split(new BigDecimal("1200.00"), LocalDate.parse("2025-07-01"),
                LocalDate.parse("2026-06-30"), LocalDate.parse("2025-06-15"));

        assertThat(parts).containsOnlyKeys(2025, 2026);
        assertThat(parts.get(2025)).isEqualByComparingTo("604.93");
        assertThat(parts.get(2026)).isEqualByComparingTo("595.07");
    }

    @Test
    void withoutServicePeriodTheInvoiceDateDecides() {
        assertThat(YearSplit.split(new BigDecimal("80.00"), null, null, LocalDate.parse("2024-12-30")))
                .containsExactly(Map.entry(2024, new BigDecimal("80.00")));
    }
}
