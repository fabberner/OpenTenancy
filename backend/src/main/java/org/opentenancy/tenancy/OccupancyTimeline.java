package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Leases and vacancy periods of one unit (requirement 058, decision 166). Only activated leases occupy the unit;
 * drafts are listed but leave the unit vacant. A gap between two leases is a vacancy; after the last lease the unit is
 * vacant without end. Before the first lease nothing is reported, because the unit's history before the program is
 * unknown. Pure.
 */
final class OccupancyTimeline {

    /** A lease as far as the timeline needs it. */
    record Period(long leaseId, LocalDate start, LocalDate end, boolean activated) {
    }

    /** One entry, newest first: a lease ({@code leaseId} set) or a vacancy. */
    record Entry(Long leaseId, LocalDate from, LocalDate to, Long days) {

        boolean vacancy() {
            return leaseId == null;
        }
    }

    /** Let today, or vacant since a date (null: never let) and possibly let again from a date. */
    record State(boolean let, LocalDate vacantSince, LocalDate letFrom) {
    }

    record Result(List<Entry> entries, State state) {
    }

    private OccupancyTimeline() {
    }

    static Result of(List<Period> leases, LocalDate today) {
        List<Period> activated = leases.stream().filter(Period::activated)
                .sorted(Comparator.comparing(Period::start).thenComparing(Period::leaseId)).toList();
        List<Entry> entries = new ArrayList<>();
        LocalDate occupiedUntil = null;
        boolean openEnded = false;
        for (Period lease : activated) {
            if (occupiedUntil != null && !openEnded && lease.start().isAfter(occupiedUntil.plusDays(1))) {
                LocalDate from = occupiedUntil.plusDays(1);
                LocalDate to = lease.start().minusDays(1);
                entries.add(new Entry(null, from, to, ChronoUnit.DAYS.between(from, to) + 1));
            }
            entries.add(new Entry(lease.leaseId(), lease.start(), lease.end(), null));
            if (lease.end() == null) {
                openEnded = true;
            } else if (occupiedUntil == null || lease.end().isAfter(occupiedUntil)) {
                occupiedUntil = lease.end();
            }
        }
        if (!openEnded && occupiedUntil != null) {
            LocalDate from = occupiedUntil.plusDays(1);
            Long days = from.isAfter(today) ? null : ChronoUnit.DAYS.between(from, today) + 1;
            entries.add(new Entry(null, from, null, days));
        }
        leases.stream().filter(l -> !l.activated())
                .forEach(l -> entries.add(new Entry(l.leaseId(), l.start(), l.end(), null)));
        entries.sort(Comparator.comparing(Entry::from).thenComparing(e -> e.vacancy() ? 0 : 1).reversed());
        return new Result(List.copyOf(entries), state(activated, today));
    }

    private static State state(List<Period> activated, LocalDate today) {
        boolean let = activated.stream().anyMatch(l -> covers(l, today));
        if (let) {
            return new State(true, null, null);
        }
        LocalDate letFrom = activated.stream().map(Period::start).filter(s -> s.isAfter(today))
                .min(Comparator.naturalOrder()).orElse(null);
        Optional<LocalDate> lastEnd = activated.stream().map(Period::end)
                .filter(e -> e != null && e.isBefore(today)).max(Comparator.naturalOrder());
        return new State(false, lastEnd.map(e -> e.plusDays(1)).orElse(null), letFrom);
    }

    private static boolean covers(Period lease, LocalDate day) {
        return !lease.start().isAfter(day) && (lease.end() == null || !lease.end().isBefore(day));
    }
}
