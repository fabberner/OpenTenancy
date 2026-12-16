package org.opentenancy.tenancy;

/**
 * When the monthly rent of a lease is due, if the lease agrees its own date (requirement 066, decision 220).
 * Without a rule the jurisdiction's default applies: the third working day in Germany, the first of the month
 * elsewhere.
 */
public enum RentDueRule {
    /** The n-th working day of the month (1–10). */
    WORKING_DAY(1, 10),
    /** A fixed day of the month (1–28). */
    DAY_OF_MONTH(1, 28),
    /** The last day of the month; no day. */
    LAST_DAY(0, 0);

    private final int minDay;
    private final int maxDay;

    RentDueRule(int minDay, int maxDay) {
        this.minDay = minDay;
        this.maxDay = maxDay;
    }

    /** Whether the rule needs a day and the given day fits it. */
    public boolean accepts(Integer day) {
        if (maxDay == 0) {
            return day == null;
        }
        return day != null && day >= minDay && day <= maxDay;
    }

    /** The rule with its day, as the accounting module reads it from a lease. */
    public record Agreed(RentDueRule rule, Integer day) {
    }
}
