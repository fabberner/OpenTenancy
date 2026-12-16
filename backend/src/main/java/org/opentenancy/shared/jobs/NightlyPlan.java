package org.opentenancy.shared.jobs;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.shared.time.TimeConfig;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

/** When a nightly job is due, also late, and when a failed one is tried again (requirement 208, decision 588). */
final class NightlyPlan {

    /** Missed days beyond these are not made up for day by day. */
    private static final int MAX_DAYS = 62;
    private static final List<Duration> RETRY = List.of(Duration.ofMinutes(10), Duration.ofHours(1),
            Duration.ofHours(4));

    private NightlyPlan() {
    }

    /** The days between {@code doneUntil} (exclusive) and {@code now} the job should have run, the latest 62. */
    static List<LocalDate> missed(String cron, Instant doneUntil, Instant now) {
        List<LocalDate> days = new ArrayList<>();
        if (Scheduled.CRON_DISABLED.equals(cron)) {
            return days;
        }
        CronExpression expression = CronExpression.parse(cron);
        ZonedDateTime end = now.atZone(TimeConfig.BUSINESS_ZONE);
        ZonedDateTime earliest = end.minusYears(1);
        ZonedDateTime start = doneUntil.atZone(TimeConfig.BUSINESS_ZONE);
        ZonedDateTime next = expression.next(start.isBefore(earliest) ? earliest : start);
        while (next != null && !next.isAfter(end)) {
            if (days.isEmpty() || !days.getLast().equals(next.toLocalDate())) {
                days.add(next.toLocalDate());
            }
            next = expression.next(next);
        }
        return days.size() <= MAX_DAYS ? days : List.copyOf(days.subList(days.size() - MAX_DAYS, days.size()));
    }

    /** Where an organization without a state starts: what was due in the last day, but not before it existed. */
    static Instant start(Instant organizationCreated, Instant now) {
        Instant yesterday = now.minus(Duration.ofDays(1));
        return organizationCreated.isAfter(yesterday) ? organizationCreated : yesterday;
    }

    /** The next attempt after the given number of failures in a row. */
    static Instant retry(int failures, Instant now) {
        return now.plus(RETRY.get(Math.min(failures, RETRY.size()) - 1));
    }

    /** The time of day of a job, so that made-up runs keep the order of the night. */
    static LocalTime timeOfDay(String cron) {
        if (Scheduled.CRON_DISABLED.equals(cron)) {
            return LocalTime.MAX;
        }
        ZonedDateTime next = CronExpression.parse(cron)
                .next(LocalDate.of(2026, 1, 1).atStartOfDay(TimeConfig.BUSINESS_ZONE).minusSeconds(1));
        return next == null ? LocalTime.MAX : next.toLocalTime();
    }
}
