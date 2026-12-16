package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Sums of ownership shares (requirement 004, decision 13), with hand-calculated examples. */
class ShareTotalTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final Long WHOLE_PROPERTY = null;

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', value = {
            // 1/2 + 1/2 = 2/2 = 1/1
            "1/2 1/2 | 1/1 | true",
            // 1/2 + 1/3 + 1/6 = 3/6 + 2/6 + 1/6 = 6/6 = 1/1
            "1/2 1/3 1/6 | 1/1 | true",
            // 1/4 + 1/4 = 2/4 = 1/2
            "1/4 1/4 | 1/2 | false",
            // 50/100 + 1/2 = 1/2 + 1/2 = 1/1 (shares are stored as entered, totals are reduced)
            "50/100 1/2 | 1/1 | true",
            // 3/7 + 2/5 = 15/35 + 14/35 = 29/35
            "3/7 2/5 | 29/35 | false",
            // 2/3 + 2/3 = 4/3 (more than the whole)
            "2/3 2/3 | 4/3 | false",
            // a single share of 1/1
            "1/1 | 1/1 | true"})
    void addsTheSharesOfOneScopeAsAReducedFraction(String shares, String expected, boolean complete) {
        List<Ownership> ownerships = new ArrayList<>();
        for (String share : shares.split(" ")) {
            String[] parts = share.split("/");
            ownerships.add(ownership(WHOLE_PROPERTY, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), null,
                    null));
        }

        List<ShareTotal> totals = ShareTotal.of(ownerships, TODAY);

        assertThat(totals).singleElement().satisfies(total -> {
            assertThat(total.fraction()).isEqualTo(expected);
            assertThat(total.complete()).isEqualTo(complete);
        });
    }

    @Test
    void countsOnlyOwnershipsValidOnTheDayWithBothEndsInclusive() {
        List<Ownership> ownerships = List.of(
                // former: ended yesterday
                ownership(WHOLE_PROPERTY, 1, 2, null, TODAY.minusDays(1)),
                // current: ends today
                ownership(WHOLE_PROPERTY, 1, 4, null, TODAY),
                // current: starts today
                ownership(WHOLE_PROPERTY, 1, 4, TODAY, null),
                // future: starts tomorrow
                ownership(WHOLE_PROPERTY, 1, 2, TODAY.plusDays(1), null));

        // 1/4 + 1/4 = 1/2
        assertThat(ShareTotal.of(ownerships, TODAY)).singleElement()
                .extracting(ShareTotal::fraction).isEqualTo("1/2");
    }

    @Test
    void sumsEachScopeSeparatelyInTheOrderOfTheOwnerships() {
        List<Ownership> ownerships = List.of(
                ownership(WHOLE_PROPERTY, 1, 2, null, null),
                ownership(7L, 1, 1, null, null),
                ownership(WHOLE_PROPERTY, 1, 2, null, null),
                ownership(8L, 1, 3, null, null),
                // a unit with former owners only has no total
                ownership(9L, 1, 1, null, TODAY.minusYears(1)));

        assertThat(ShareTotal.of(ownerships, TODAY))
                .extracting(ShareTotal::unitId, ShareTotal::fraction, ShareTotal::complete)
                .containsExactly(
                        tuple(null, "1/1", true),
                        tuple(7L, "1/1", true),
                        tuple(8L, "1/3", false));
    }

    @Test
    void handlesCommonDenominatorsBeyondTheRangeOfLong() {
        int[] primes = {9973, 9967, 9949, 9941, 9931};
        List<Ownership> ownerships = new ArrayList<>();
        BigInteger product = BigInteger.ONE;
        for (int prime : primes) {
            ownerships.add(ownership(WHOLE_PROPERTY, 1, prime, null, null));
            product = product.multiply(BigInteger.valueOf(prime));
        }

        ShareTotal total = ShareTotal.of(ownerships, TODAY).getFirst();

        // The denominators are distinct primes, so the sum cannot be reduced: its denominator is their product.
        assertThat(product).isGreaterThan(BigInteger.valueOf(Long.MAX_VALUE));
        assertThat(total.denominator()).isEqualTo(product);
        assertThat(total.complete()).isFalse();
    }

    @Test
    void statusIsRelativeToTheDay() {
        assertThat(OwnershipStatus.of(data(null, null), TODAY)).isEqualTo(OwnershipStatus.CURRENT);
        assertThat(OwnershipStatus.of(data(TODAY, TODAY), TODAY)).isEqualTo(OwnershipStatus.CURRENT);
        assertThat(OwnershipStatus.of(data(TODAY.plusDays(1), null), TODAY)).isEqualTo(OwnershipStatus.FUTURE);
        assertThat(OwnershipStatus.of(data(null, TODAY.minusDays(1)), TODAY)).isEqualTo(OwnershipStatus.FORMER);
    }

    private static OwnershipData data(LocalDate from, LocalDate to) {
        return new OwnershipData(null, 1, 1, 1, from, to);
    }

    private static Ownership ownership(Long unitId, int numerator, int denominator, LocalDate from, LocalDate to) {
        return new Ownership(1, 1, "Property", unitId == null ? null : "Unit " + unitId, "Owner",
                new OwnershipData(unitId, 1, numerator, denominator, from, to), 0);
    }
}
