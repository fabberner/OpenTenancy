package org.opentenancy.shared.time;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.jooq.Field;
import org.jooq.impl.DSL;

/**
 * Days in the business zone. The application and the database run in UTC, where the day changes one or two hours later
 * than in Berlin: a stored time must not become a date without its zone.
 */
public final class BusinessDays {

    /** Today in the database, instead of {@code CURRENT_DATE}, which is the day in the zone of the connection. */
    public static final Field<LocalDate> TODAY = DSL.field("(now() AT TIME ZONE {0})::date", LocalDate.class,
            DSL.inline(TimeConfig.BUSINESS_ZONE.getId()));

    private BusinessDays() {
    }

    public static LocalDate dayOf(OffsetDateTime at) {
        return dayOf(at.toInstant());
    }

    public static LocalDate dayOf(Instant at) {
        return LocalDate.ofInstant(at, TimeConfig.BUSINESS_ZONE);
    }

    /** The first moment of the day. */
    public static OffsetDateTime startOf(LocalDate day) {
        return day.atStartOfDay(TimeConfig.BUSINESS_ZONE).toOffsetDateTime();
    }

    /** Today, for code without a clock. */
    public static LocalDate today() {
        return LocalDate.now(TimeConfig.BUSINESS_ZONE);
    }
}
