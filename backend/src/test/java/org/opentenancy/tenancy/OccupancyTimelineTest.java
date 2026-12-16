package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.tenancy.OccupancyTimeline.Entry;
import org.opentenancy.tenancy.OccupancyTimeline.Period;
import org.opentenancy.tenancy.OccupancyTimeline.Result;
import org.junit.jupiter.api.Test;

/** Leases and vacancy periods of a unit (requirement 058). */
class OccupancyTimelineTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 15);

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    @Test
    void aGapBetweenTwoLeasesIsAVacancyWithItsDays() {
        Result r = OccupancyTimeline.of(List.of(
                new Period(1, d("2024-01-01"), d("2026-12-31"), true),
                new Period(2, d("2027-03-01"), null, true)), TODAY);

        // 01.01.2027 – 28.02.2027: 31 + 28 = 59 days.
        assertThat(r.entries()).containsExactly(
                new Entry(2L, d("2027-03-01"), null, null),
                new Entry(null, d("2027-01-01"), d("2027-02-28"), 59L),
                new Entry(1L, d("2024-01-01"), d("2026-12-31"), null));
        assertThat(r.state().let()).isTrue();
    }

    @Test
    void aLeaseEndingTheDayBeforeTheNextStartsLeavesNoGap() {
        Result r = OccupancyTimeline.of(List.of(
                new Period(1, d("2024-01-01"), d("2026-12-31"), true),
                new Period(2, d("2027-01-01"), null, true)), TODAY);

        assertThat(r.entries()).noneMatch(Entry::vacancy);
    }

    @Test
    void afterTheLastLeaseTheUnitIsVacantSinceTheDayAfterItsEnd() {
        Result r = OccupancyTimeline.of(List.of(new Period(1, d("2024-01-01"), d("2027-02-28"), true)), TODAY);

        // 01.03.2027 – 15.03.2027 inclusive: 15 days so far.
        assertThat(r.entries().getFirst()).isEqualTo(new Entry(null, d("2027-03-01"), null, 15L));
        assertThat(r.state().let()).isFalse();
        assertThat(r.state().vacantSince()).isEqualTo(d("2027-03-01"));
        assertThat(r.state().letFrom()).isNull();
    }

    @Test
    void aFutureLeaseEndsTheVacancyAndIsShownAsLetFrom() {
        Result r = OccupancyTimeline.of(List.of(
                new Period(1, d("2024-01-01"), d("2027-02-28"), true),
                new Period(2, d("2027-05-01"), null, true)), TODAY);

        assertThat(r.entries()).contains(new Entry(null, d("2027-03-01"), d("2027-04-30"), 61L));
        assertThat(r.state().vacantSince()).isEqualTo(d("2027-03-01"));
        assertThat(r.state().letFrom()).isEqualTo(d("2027-05-01"));
    }

    @Test
    void aUnitThatWasNeverLetIsVacantWithoutDate() {
        Result r = OccupancyTimeline.of(List.of(), TODAY);

        assertThat(r.entries()).isEmpty();
        assertThat(r.state()).isEqualTo(new OccupancyTimeline.State(false, null, null));
    }

    @Test
    void draftsAreListedButDoNotOccupyTheUnit() {
        Result r = OccupancyTimeline.of(List.of(
                new Period(1, d("2024-01-01"), d("2027-02-28"), true),
                new Period(2, d("2027-04-01"), null, false)), TODAY);

        assertThat(r.entries()).extracting(Entry::leaseId).containsExactly(2L, null, 1L);
        assertThat(r.state().letFrom()).isNull();
        assertThat(r.state().vacantSince()).isEqualTo(d("2027-03-01"));
    }

    @Test
    void anOpenEndedLeaseLeavesNoTrailingVacancy() {
        Result r = OccupancyTimeline.of(List.of(new Period(1, d("2024-01-01"), null, true)), TODAY);

        assertThat(r.entries()).containsExactly(new Entry(1L, d("2024-01-01"), null, null));
    }
}
