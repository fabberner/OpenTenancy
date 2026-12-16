package org.opentenancy.shared.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

/** When nightly jobs are due, also after the application was off (requirement 208). Times are Europe/Berlin. */
class NightlyPlanTest {

    private static final String NIGHTLY = "0 0 2 * * *";
    private static final String MONTHLY = "0 30 6 5 * *";

    @Test
    void aJobIsDueOnceItsTimeHasPassed() {
        // 2026-12-14 02:00 in Berlin is 01:00 UTC.
        Instant yesterday = Instant.parse("2026-12-13T01:00:05Z");
        assertThat(NightlyPlan.missed(NIGHTLY, yesterday, Instant.parse("2026-12-14T00:59:59Z"))).isEmpty();
        assertThat(NightlyPlan.missed(NIGHTLY, yesterday, Instant.parse("2026-12-14T01:00:00Z")))
                .containsExactly(LocalDate.of(2026, 12, 14));
    }

    @Test
    void everyMissedDayCounts() {
        assertThat(NightlyPlan.missed(NIGHTLY, Instant.parse("2026-12-11T17:00:00Z"),
                Instant.parse("2026-12-14T07:00:00Z"))).containsExactly(LocalDate.of(2026, 12, 12),
                LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 14));
        assertThat(NightlyPlan.missed(MONTHLY, Instant.parse("2026-10-05T05:00:00Z"),
                Instant.parse("2026-12-14T07:00:00Z"))).containsExactly(LocalDate.of(2026, 11, 5),
                LocalDate.of(2026, 12, 5));
    }

    @Test
    void aLongBreakIsLimitedToTheLatestDays() {
        assertThat(NightlyPlan.missed(NIGHTLY, Instant.parse("2020-01-01T00:00:00Z"),
                Instant.parse("2026-12-14T07:00:00Z"))).hasSize(62).endsWith(LocalDate.of(2026, 12, 14));
    }

    @Test
    void aJobSwitchedOffIsNeverDue() {
        assertThat(NightlyPlan.missed("-", Instant.EPOCH, Instant.parse("2026-12-14T07:00:00Z"))).isEmpty();
        assertThat(NightlyPlan.timeOfDay("-")).isEqualTo(LocalTime.MAX);
    }

    @Test
    void anOrganizationWithoutStateStartsADayAgoButNotBeforeItExisted() {
        Instant now = Instant.parse("2026-12-14T07:00:00Z");
        assertThat(NightlyPlan.start(Instant.parse("2025-01-01T00:00:00Z"), now))
                .isEqualTo(Instant.parse("2026-12-13T07:00:00Z"));
        assertThat(NightlyPlan.start(now.minusSeconds(60), now)).isEqualTo(now.minusSeconds(60));
    }

    @Test
    void failedJobsAreTriedAgainEverMoreRarely() {
        Instant now = Instant.parse("2026-12-14T07:00:00Z");
        assertThat(NightlyPlan.retry(1, now)).isEqualTo(now.plus(Duration.ofMinutes(10)));
        assertThat(NightlyPlan.retry(2, now)).isEqualTo(now.plus(Duration.ofHours(1)));
        assertThat(NightlyPlan.retry(3, now)).isEqualTo(now.plus(Duration.ofHours(4)));
        assertThat(NightlyPlan.retry(20, now)).isEqualTo(now.plus(Duration.ofHours(4)));
    }

    @Test
    void theTimeOfDayKeepsTheOrderOfTheNight() {
        assertThat(NightlyPlan.timeOfDay(NIGHTLY)).isEqualTo(LocalTime.of(2, 0));
        assertThat(NightlyPlan.timeOfDay("0 0 0 * * *")).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(NightlyPlan.timeOfDay(MONTHLY)).isEqualTo(LocalTime.of(6, 30));
    }
}
