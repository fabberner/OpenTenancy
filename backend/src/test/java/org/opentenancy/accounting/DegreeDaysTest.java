package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Degree days of § 9b HeizkostenV (decision 99). */
class DegreeDaysTest {

    @Test
    void aWholeYearIsOne() {
        assertThat(DegreeDays.share(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31)))
                .isEqualByComparingTo("1");
    }

    @Test
    void januaryToJuneAre583AndAThirdPerMille() {
        // 170 + 150 + 130 + 80 + 40 + 13⅓ = 583⅓ ‰.
        assertThat(DegreeDays.share(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 6, 30))
                .setScale(6, RoundingMode.HALF_UP)).isEqualByComparingTo("0.583333");
    }

    @Test
    void partialMonthsCountByDays() {
        // 16 to 31 January: 170 ‰ × 16/31 = 87.7419 ‰; February 2024 (leap year), 1–14: 150 × 14/29 = 72.4138 ‰.
        assertThat(DegreeDays.share(LocalDate.of(2025, 1, 16), LocalDate.of(2025, 1, 31))
                .setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo(new BigDecimal("0.0877419"));
        assertThat(DegreeDays.share(LocalDate.of(2024, 2, 1), LocalDate.of(2024, 2, 14))
                .setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo(new BigDecimal("0.0724138"));
    }
}
