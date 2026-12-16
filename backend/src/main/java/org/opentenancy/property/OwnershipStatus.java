package org.opentenancy.property;

import java.time.LocalDate;

import org.opentenancy.shared.validation.Period;

/** Whether an ownership is valid on a given day; both ends of the period are inclusive. */
enum OwnershipStatus {
    CURRENT,
    FUTURE,
    FORMER;

    static OwnershipStatus of(Period period, LocalDate day) {
        if (period.validFrom() != null && period.validFrom().isAfter(day)) {
            return FUTURE;
        }
        if (period.validTo() != null && period.validTo().isBefore(day)) {
            return FORMER;
        }
        return CURRENT;
    }
}
