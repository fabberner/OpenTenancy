package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.MissingRent.AgeBand;
import org.opentenancy.accounting.MissingRent.MissingCharge;
import org.opentenancy.tenancy.RentComponentType;
import org.junit.jupiter.api.Test;

/** When unpaid rent counts as missing (requirement 066, decisions 221, 231). */
class MissingRentTest {

    private static final LocalDate DUE = LocalDate.parse("2026-12-03");

    @Test
    void missingOnlyAfterTheDueDatePlusTheDays() {
        // Due 03.12., 3 days: 04.–06.12. are still within the days, missing from 07.12.
        assertThat(MissingRent.isMissing(DUE, LocalDate.parse("2026-12-06"), 3)).isFalse();
        assertThat(MissingRent.isMissing(DUE, LocalDate.parse("2026-12-07"), 3)).isTrue();
        // 0 days: missing from the day after the due date.
        assertThat(MissingRent.isMissing(DUE, LocalDate.parse("2026-12-03"), 0)).isFalse();
        assertThat(MissingRent.isMissing(DUE, LocalDate.parse("2026-12-04"), 0)).isTrue();
    }

    @Test
    void onlyOpenChargesPastTheDaysCountOldestFirst() {
        List<OpenCharge> open = List.of(
                new OpenCharge(3, ChargeType.RENT, RentComponentType.BASE_RENT, DUE, new BigDecimal("700.00")),
                new OpenCharge(2, ChargeType.RENT, RentComponentType.BASE_RENT, LocalDate.parse("2026-11-03"),
                        new BigDecimal("120.00")),
                new OpenCharge(4, ChargeType.RENT, RentComponentType.BASE_RENT, LocalDate.parse("2027-01-06"),
                        new BigDecimal("700.00")),
                new OpenCharge(5, ChargeType.OTHER, null, LocalDate.parse("2026-10-01"), BigDecimal.ZERO));

        List<MissingCharge> missing = MissingRent.missing(open, Map.of(2L, LocalDate.parse("2026-11-01")),
                LocalDate.parse("2026-12-07"), 3);

        assertThat(missing).extracting(MissingCharge::chargeId, MissingCharge::daysOverdue)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2L, 34L),
                        org.assertj.core.groups.Tuple.tuple(3L, 4L));
        assertThat(missing.getFirst().periodFrom()).isEqualTo("2026-11-01");
    }

    @Test
    void ageBands() {
        assertThat(AgeBand.of(30)).isEqualTo(AgeBand.UP_TO_30);
        assertThat(AgeBand.of(31)).isEqualTo(AgeBand.DAYS_31_TO_60);
        assertThat(AgeBand.of(60)).isEqualTo(AgeBand.DAYS_31_TO_60);
        assertThat(AgeBand.of(61)).isEqualTo(AgeBand.DAYS_61_TO_90);
        assertThat(AgeBand.of(91)).isEqualTo(AgeBand.OVER_90);
    }
}
