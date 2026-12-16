package org.opentenancy.accounting;

import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.tenancy.LeaseBilling;
import org.opentenancy.tenancy.RentDueRule;

/**
 * The due date of a lease's monthly rent (requirement 066, decision 220): the lease's own rule, or the default of
 * its jurisdiction ({@link RentDueLaw}). Working days are Monday to Friday; in Germany also without the nationwide
 * public holidays (decision 23).
 */
final class RentDueDates {

    private RentDueDates() {
    }

    static LocalDate dueDate(LeaseBilling lease, YearMonth month) {
        RentDueRule.Agreed agreed = lease.rentDue();
        if (agreed == null) {
            return RentDueLaw.of(lease.jurisdiction()).dueDate(month);
        }
        return switch (agreed.rule()) {
            case WORKING_DAY -> WorkingDays.nthWorkingDay(month, agreed.day(),
                    lease.jurisdiction().covers(LegalArea.RENT_DUE));
            case DAY_OF_MONTH -> month.atDay(agreed.day());
            case LAST_DAY -> month.atEndOfMonth();
        };
    }
}
