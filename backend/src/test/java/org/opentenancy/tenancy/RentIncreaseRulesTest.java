package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Dates and amounts of rent increases with the hand-calculated examples of requirement 010. */
class RentIncreaseRulesTest {

    @Test
    void indexRentFollowsTheIndexChange() {
        // 800.00 × 121.8 ÷ 117.4 = 829.9829… → 829.98.
        assertThat(RentIncreaseRules.indexRent(new BigDecimal("800.00"), new BigDecimal("117.4"),
                new BigDecimal("121.8"))).isEqualByComparingTo("829.98");
    }

    @ParameterizedTest
    @CsvSource({
        // Received 20 May 2027 → from the start of the month after next: 1 July 2027.
        "2027-05-20, 2027-07-01",
        "2027-01-31, 2027-03-01",
        "2027-12-31, 2028-02-01",
    })
    void indexIncreaseTakesEffectAtTheStartOfTheMonthAfterNext(LocalDate received, LocalDate effective) {
        assertThat(RentIncreaseRules.indexEffectiveDate(received)).isEqualTo(effective);
    }

    @ParameterizedTest
    @CsvSource({
        // Received 10 March 2027 → consent until 31 May 2027, effective from 1 June 2027.
        "2027-03-10, 2027-05-31, 2027-06-01",
        "2027-01-31, 2027-03-31, 2027-04-01",
        // Leap year: received 31 December 2027 → consent until 29 February 2028.
        "2027-12-31, 2028-02-29, 2028-03-01",
    })
    void comparativeRentConsentDeadlineAndEffectiveDate(LocalDate received, LocalDate deadline, LocalDate effective) {
        assertThat(RentIncreaseRules.consentDeadline(received)).isEqualTo(deadline);
        assertThat(RentIncreaseRules.comparativeEffectiveDate(received)).isEqualTo(effective);
    }

    @Test
    void comparativeRentWaitingPeriods() {
        // Last increase 1 April 2023: declaration from 1 April 2024, effect from 1 July 2024.
        LocalDate last = LocalDate.of(2023, 4, 1);
        assertThat(RentIncreaseRules.earliestComparativeDeclaration(last)).isEqualTo(LocalDate.of(2024, 4, 1));
        assertThat(RentIncreaseRules.earliestComparativeEffect(last)).isEqualTo(LocalDate.of(2024, 7, 1));
        assertThat(RentIncreaseRules.earliestIndexEffect(last)).isEqualTo(LocalDate.of(2024, 4, 1));
    }

    @Test
    void cappingLimitWithinThreeYears() {
        // 700.00 three years before, 20 %: at most 840.00 (from 760.00 at most +80.00); 15 %: 805.00.
        assertThat(RentIncreaseRules.cappedRent(new BigDecimal("700.00"), 20, BigDecimal.ZERO))
                .isEqualByComparingTo("840.00");
        assertThat(RentIncreaseRules.cappedRent(new BigDecimal("700.00"), 15, BigDecimal.ZERO))
                .isEqualByComparingTo("805.00");
        // A modernization increase of 50.00 within the three years is not counted: 890.00.
        assertThat(RentIncreaseRules.cappedRent(new BigDecimal("700.00"), 20, new BigDecimal("50.00")))
                .isEqualByComparingTo("890.00");
    }
}
