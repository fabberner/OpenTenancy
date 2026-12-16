package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The changeable fields of a lease itself (requirement 006); the index base for index leases (requirement 010). */
record LeaseData(
        LeaseUsage usage,
        LocalDate contractDate,
        LocalDate startDate,
        LocalDate endDate,
        Integer noticePeriodMonths,
        LocalDate handoverOfKeysDate,
        LocalDate moveInDate,
        LocalDate moveOutDate,
        LocalDate keyReturnDate,
        RentType rentType,
        String description,
        LocalDate indexBaseMonth,
        BigDecimal indexBaseValue,
        RentDueRule rentDueRule,
        Integer rentDueDay) {

    /** The lease's own due date of the rent, or empty for the jurisdiction's default (requirement 066). */
    RentDueRule.Agreed rentDue() {
        return rentDueRule == null ? null : new RentDueRule.Agreed(rentDueRule, rentDueDay);
    }

    @Override
    public String toString() {
        return "LeaseData[start=" + startDate + ", end=" + endDate + ", redacted]";
    }
}
