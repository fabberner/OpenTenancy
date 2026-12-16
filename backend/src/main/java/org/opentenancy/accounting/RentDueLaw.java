package org.opentenancy.accounting;

import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.LegalArea;

/** When the rent and the house money of a month are due, per jurisdiction (requirement 064, ADR-033). */
public interface RentDueLaw {

    /** Germany: the third working day of the month (§ 556b BGB, decision 23); also for house money (decision 105). */
    RentDueLaw GERMANY = WorkingDays::thirdWorkingDay;

    /** Framework (Austria, Switzerland, other countries): the first day of the month (decision 198). */
    RentDueLaw FIRST_OF_MONTH = month -> month.atDay(1);

    LocalDate dueDate(YearMonth month);

    static RentDueLaw of(Jurisdiction jurisdiction) {
        return jurisdiction.covers(LegalArea.RENT_DUE) ? GERMANY : FIRST_OF_MONTH;
    }
}
