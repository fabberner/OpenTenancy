package org.opentenancy.accounting;

import java.time.LocalDate;
import java.time.YearMonth;

/** A class that breaks ADR-033 on purpose: {@code JurisdictionArchitectureTest} must find it. */
public final class GermanRuleBypass {

    private GermanRuleBypass() {
    }

    static LocalDate dueDate(YearMonth month) {
        return WorkingDays.thirdWorkingDay(month);
    }
}
