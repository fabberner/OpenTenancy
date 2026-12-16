package org.opentenancy.transfer;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * How often the automatic export runs (decision 584): at 5:00 every day, on Sundays or on the first of the month, after
 * the nightly jobs and the backup.
 */
enum ExportFrequency {
    DAILY,
    WEEKLY,
    MONTHLY;

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalTime TIME = LocalTime.of(5, 0);

    /** The latest time up to now at which an export was due. */
    Instant last(Instant now) {
        ZonedDateTime local = now.atZone(ZONE);
        ZonedDateTime time = at(onOrBefore(local.toLocalDate()));
        return (time.isAfter(local) ? at(onOrBefore(time.toLocalDate().minusDays(1))) : time).toInstant();
    }

    /** The first time after now at which an export is due. */
    Instant next(Instant now) {
        LocalDate last = last(now).atZone(ZONE).toLocalDate();
        return at(switch (this) {
            case DAILY -> last.plusDays(1);
            case WEEKLY -> last.plusWeeks(1);
            case MONTHLY -> last.plusMonths(1);
        }).toInstant();
    }

    private LocalDate onOrBefore(LocalDate day) {
        return switch (this) {
            case DAILY -> day;
            case WEEKLY -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
            case MONTHLY -> day.withDayOfMonth(1);
        };
    }

    private static ZonedDateTime at(LocalDate day) {
        return day.atTime(TIME).atZone(ZONE);
    }
}
