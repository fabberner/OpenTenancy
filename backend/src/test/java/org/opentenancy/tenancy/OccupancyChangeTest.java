package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.tenancy.OccupancyChange.Insert;
import org.opentenancy.tenancy.OccupancyChange.Result;
import org.opentenancy.tenancy.OccupancyChange.Update;
import org.junit.jupiter.api.Test;

/** Occupancy after a co-resident moves in or out (requirement 061, decision 174). */
class OccupancyChangeTest {

    private static final OccupancyPeriod SINCE_2025 = new OccupancyPeriod(1, LocalDate.of(2025, 1, 1), null, 2, 0);

    @Test
    void aPartnerMovingInStartsAPeriodWithOneMorePerson() {
        // Two tenants; a partner moves in on 01.07.2027: three persons from then on.
        Result result = OccupancyChange.apply(List.of(SINCE_2025), LocalDate.of(2027, 7, 1), 1);

        assertThat(result.insert()).isEqualTo(new Insert(LocalDate.of(2027, 7, 1), 3));
        assertThat(result.updates()).isEmpty();
    }

    @Test
    void aPeriodStartingOnTheDateAndLaterPeriodsChange() {
        OccupancyPeriod july = new OccupancyPeriod(2, LocalDate.of(2027, 7, 1), null, 3, 4);
        OccupancyPeriod later = new OccupancyPeriod(3, LocalDate.of(2028, 1, 1), null, 4, 1);

        Result result = OccupancyChange.apply(List.of(SINCE_2025, july, later), LocalDate.of(2027, 7, 1), -1);

        assertThat(result.insert()).isNull();
        assertThat(result.updates()).containsExactly(new Update(2, LocalDate.of(2027, 7, 1), 2, 4),
                new Update(3, LocalDate.of(2028, 1, 1), 3, 1));
    }

    @Test
    void theNumberOfPersonsStaysBetweenZeroAndTwenty() {
        OccupancyPeriod none = new OccupancyPeriod(1, LocalDate.of(2025, 1, 1), null, 0, 0);
        assertThatThrownBy(() -> OccupancyChange.apply(List.of(none), LocalDate.of(2027, 1, 1), -1))
                .isInstanceOf(FieldValidationException.class);
    }
}
