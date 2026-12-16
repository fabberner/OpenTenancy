package org.opentenancy.tenancy;

import java.time.LocalDate;

/** Derived status of a lease; only "draft" (not activated) is stored (requirement 006). */
public enum LeaseStatus {
    DRAFT,
    FUTURE,
    ACTIVE,
    TERMINATED,
    ENDED;

    /** Both ends of the lease period are inclusive. */
    static LeaseStatus of(boolean activated, LocalDate start, LocalDate end, LocalDate today) {
        if (!activated) {
            return DRAFT;
        }
        if (start.isAfter(today)) {
            return FUTURE;
        }
        if (end == null) {
            return ACTIVE;
        }
        return end.isBefore(today) ? ENDED : TERMINATED;
    }
}
