package org.opentenancy.processes;

import java.time.LocalDate;

/** Deadlines of process steps (requirement 062, decision 186): calendar days from the reference date or the start. */
final class ProcessDeadlines {

    private ProcessDeadlines() {
    }

    static LocalDate due(LocalDate start, LocalDate reference, boolean fromStart, int offsetDays) {
        return (fromStart ? start : reference).plusDays(offsetDays);
    }
}
