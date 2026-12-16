package org.opentenancy.tickets;

import java.util.Set;

/**
 * Processing state of a ticket (decision 56): NEW → IN_PROGRESS ⇄ WAITING → DONE, or CANCELLED from any open state.
 * Done and cancelled tickets can be reopened (back to IN_PROGRESS); no ticket returns to NEW.
 */
public enum TicketStatus {
    NEW,
    IN_PROGRESS,
    WAITING,
    DONE,
    CANCELLED;

    public boolean isClosed() {
        return this == DONE || this == CANCELLED;
    }

    /** The statuses a ticket can change to from this one. */
    Set<TicketStatus> next() {
        return switch (this) {
            case NEW -> Set.of(IN_PROGRESS, WAITING, DONE, CANCELLED);
            case IN_PROGRESS -> Set.of(WAITING, DONE, CANCELLED);
            case WAITING -> Set.of(IN_PROGRESS, DONE, CANCELLED);
            case DONE, CANCELLED -> Set.of(IN_PROGRESS);
        };
    }

    boolean canChangeTo(TicketStatus target) {
        return next().contains(target);
    }
}
