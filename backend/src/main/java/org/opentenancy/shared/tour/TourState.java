package org.opentenancy.shared.tour;

import java.time.Instant;

/**
 * Whether a user has seen the interactive tour (requirement 052, decision 149): NEW and POSTPONED offer it after the
 * login, SEEN (finished, skipped or "don't show again") does not. Setting NEW offers it again.
 */
public enum TourState {
    NEW,
    POSTPONED,
    SEEN;

    public static TourState of(Instant seenAt, boolean postponed) {
        if (seenAt != null) {
            return SEEN;
        }
        return postponed ? POSTPONED : NEW;
    }
}
