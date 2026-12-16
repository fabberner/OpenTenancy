package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How the occupancy periods of a lease change when a person moves in or out (requirement 061, decision 174): from the
 * date on, every period has one person more (or less). A period starting on the date is changed; otherwise a new
 * period starts on the date with the number of the period it falls into. Periods before the date stay. Pure.
 */
final class OccupancyChange {

    /** Change the number of persons of a stored period. */
    record Update(long periodId, LocalDate validFrom, int persons, int version) {
    }

    /** A new period. */
    record Insert(LocalDate validFrom, int persons) {
    }

    record Result(List<Update> updates, Insert insert) {
    }

    static final int MAX_PERSONS = 20;

    private OccupancyChange() {
    }

    static Result apply(List<OccupancyPeriod> periods, LocalDate date, int delta) {
        List<OccupancyPeriod> sorted = periods.stream().sorted(Comparator.comparing(OccupancyPeriod::validFrom))
                .toList();
        List<Update> updates = new ArrayList<>();
        Insert insert = null;
        boolean startsOnDate = sorted.stream().anyMatch(p -> p.validFrom().equals(date));
        if (!startsOnDate) {
            int current = sorted.stream().filter(p -> !p.validFrom().isAfter(date))
                    .reduce((a, b) -> b).map(OccupancyPeriod::numberOfPersons).orElse(0);
            insert = new Insert(date, bounded(current + delta));
        }
        for (OccupancyPeriod p : sorted) {
            if (!p.validFrom().isBefore(date)) {
                updates.add(new Update(p.id(), p.validFrom(), bounded(p.numberOfPersons() + delta), p.version()));
            }
        }
        return new Result(updates, insert);
    }

    private static int bounded(int persons) {
        if (persons < 0 || persons > MAX_PERSONS) {
            throw new org.opentenancy.shared.api.FieldValidationException("numberOfPersons", "Range");
        }
        return persons;
    }
}
