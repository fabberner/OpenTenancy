package org.opentenancy.tenancy;

import java.time.Instant;
import java.time.LocalDate;

/** A lease without its parts. */
record Lease(long id, long propertyId, String propertyName, boolean propertyArchived, String reference,
        LeaseData data, Instant activatedAt, int version) {

    boolean activated() {
        return activatedAt != null;
    }

    LeaseStatus status(LocalDate today) {
        return LeaseStatus.of(activated(), data.startDate(), data.endDate(), today);
    }

    /** Whether the lease covers the day (both ends inclusive). */
    boolean covers(LocalDate day) {
        return !data.startDate().isAfter(day) && (data.endDate() == null || !data.endDate().isBefore(day));
    }
}
