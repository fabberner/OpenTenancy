package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Hand-calculated examples of requirement 012. */
class PeriodShareTest {

    private static final LocalDate YEAR_START = LocalDate.of(2027, 1, 1);
    private static final LocalDate YEAR_END = LocalDate.of(2027, 12, 31);

    @Test
    void insuranceAcrossTheYearChangeCountsByDays() {
        // 1,460.00 for 1 Jul 2026 – 30 Jun 2027 (365 days); 2027 has 181 of them: 1,460.00 × 181/365 = 724.00.
        assertThat(share("1460.00", "2026-07-01", "2027-06-30", "2026-06-15")).isEqualByComparingTo("724.00");
        // 2026 has the other 184 days: 1,460.00 × 184/365 = 736.00; together the full amount.
        assertThat(PeriodShare.of(new BigDecimal("1460.00"), LocalDate.of(2026, 7, 1), LocalDate.of(2027, 6, 30),
                LocalDate.of(2026, 6, 15), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .isEqualByComparingTo("736.00");
    }

    @Test
    void leapYearsHave366Days() {
        // 1,000.00 for 1 Jul 2027 – 30 Jun 2028 (366 days, 29 Feb 2028); 2027 has 184 days:
        // 1,000.00 × 184/366 = 502.7322... → 502.73.
        assertThat(share("1000.00", "2027-07-01", "2028-06-30", "2027-07-01")).isEqualByComparingTo("502.73");
    }

    @Test
    void servicePeriodInsideOrOutsideThePeriod() {
        assertThat(share("300.00", "2027-03-01", "2027-03-31", "2027-04-10")).isEqualByComparingTo("300.00");
        assertThat(share("300.00", "2026-03-01", "2026-03-31", "2027-01-10")).isEqualByComparingTo("0.00");
        // One day of a two-day period: 0.05 / 2 = 0.025 → 0.03 (HALF_UP).
        assertThat(share("0.05", "2027-12-31", "2028-01-01", "2028-01-05")).isEqualByComparingTo("0.03");
    }

    @Test
    void withoutServicePeriodTheInvoiceDateCounts() {
        assertThat(share("250.00", null, null, "2027-12-31")).isEqualByComparingTo("250.00");
        assertThat(share("250.00", null, null, "2028-01-01")).isEqualByComparingTo("0.00");
    }

    @Test
    void daysIncludeBothEnds() {
        assertThat(PeriodShare.days(YEAR_START, YEAR_END)).isEqualTo(365);
        assertThat(PeriodShare.overlapDays(LocalDate.of(2027, 6, 30), LocalDate.of(2027, 7, 1), YEAR_START,
                LocalDate.of(2027, 6, 30))).isEqualTo(1);
    }

    private static BigDecimal share(String amount, String from, String to, String invoiceDate) {
        return PeriodShare.of(new BigDecimal(amount), from == null ? null : LocalDate.parse(from),
                to == null ? null : LocalDate.parse(to), LocalDate.parse(invoiceDate), YEAR_START, YEAR_END);
    }
}
