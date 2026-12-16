package org.opentenancy.processes;

import java.time.LocalDate;

/** The dates of a schedule (requirement 062, decision 185): the first date and then every interval. Pure. */
final class Schedules {

    /** A scheduled process starts this many days before its date. */
    static final int LEAD_DAYS = 30;

    private Schedules() {
    }

    /** The first date of the schedule after the last one started for (or the first date). */
    static LocalDate next(LocalDate first, int intervalMonths, LocalDate lastStartedFor) {
        if (lastStartedFor == null) {
            return first;
        }
        LocalDate next = first;
        int n = 0;
        while (!next.isAfter(lastStartedFor)) {
            n++;
            next = first.plusMonths((long) n * intervalMonths);
        }
        return next;
    }
}
