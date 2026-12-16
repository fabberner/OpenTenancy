package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.tenancy.LeaseBilling;
import org.opentenancy.tenancy.LeaseBilling.Term;
import org.opentenancy.tenancy.RentComponent;
import org.opentenancy.tenancy.RentComponentType;
import org.opentenancy.tenancy.RentDueRule;
import org.junit.jupiter.api.Test;

/**
 * Due dates per lease (requirement 066, decision 220), checked against the calendar by hand: December 2026 starts
 * on a Tuesday; 1 January 2027 is a Friday and a holiday, 2 and 3 January are a weekend.
 */
class RentDueDatesTest {

    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);
    private static final YearMonth JANUARY = YearMonth.of(2027, 1);

    @Test
    void withoutOwnRuleTheJurisdictionDecides() {
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, null), DECEMBER)).isEqualTo("2026-12-03");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, null), JANUARY)).isEqualTo("2027-01-06");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.AT, null), JANUARY)).isEqualTo("2027-01-01");
    }

    @Test
    void workingDaysSkipWeekendsAndGermanHolidays() {
        RentDueRule.Agreed first = new RentDueRule.Agreed(RentDueRule.WORKING_DAY, 1);
        RentDueRule.Agreed third = new RentDueRule.Agreed(RentDueRule.WORKING_DAY, 3);

        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, first), DECEMBER)).isEqualTo("2026-12-01");
        // 4 January is the first working day of 2027.
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, first), JANUARY)).isEqualTo("2027-01-04");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, third), JANUARY)).isEqualTo("2027-01-06");
        // Outside Germany the German New Year holiday does not count, only the weekend.
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.AT, first), JANUARY)).isEqualTo("2027-01-01");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.AT, third), JANUARY)).isEqualTo("2027-01-05");
    }

    @Test
    void fixedDayAndLastDayOfTheMonth() {
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, new RentDueRule.Agreed(RentDueRule.DAY_OF_MONTH, 15)),
                DECEMBER)).isEqualTo("2026-12-15");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, new RentDueRule.Agreed(RentDueRule.LAST_DAY, null)),
                DECEMBER)).isEqualTo("2026-12-31");
        assertThat(RentDueDates.dueDate(lease(Jurisdiction.DE, new RentDueRule.Agreed(RentDueRule.LAST_DAY, null)),
                YearMonth.of(2027, 2))).isEqualTo("2027-02-28");
    }

    @Test
    void theChargesOfALeaseUseItsOwnRule() {
        LeaseBilling lease = lease(Jurisdiction.DE, new RentDueRule.Agreed(RentDueRule.DAY_OF_MONTH, 15));

        assertThat(ChargeGenerator.targets(lease, null, JANUARY)).extracting(TargetCharge::dueDate)
                .containsOnly(LocalDate.parse("2026-12-15"), LocalDate.parse("2027-01-15"));
    }

    @Test
    void rulesAcceptOnlyTheirDays() {
        assertThat(RentDueRule.WORKING_DAY.accepts(10)).isTrue();
        assertThat(RentDueRule.WORKING_DAY.accepts(11)).isFalse();
        assertThat(RentDueRule.DAY_OF_MONTH.accepts(28)).isTrue();
        assertThat(RentDueRule.DAY_OF_MONTH.accepts(29)).isFalse();
        assertThat(RentDueRule.DAY_OF_MONTH.accepts(null)).isFalse();
        assertThat(RentDueRule.LAST_DAY.accepts(null)).isTrue();
        assertThat(RentDueRule.LAST_DAY.accepts(31)).isFalse();
    }

    private static LeaseBilling lease(Jurisdiction jurisdiction, RentDueRule.Agreed rule) {
        return new LeaseBilling(1, LocalDate.parse("2026-12-01"), null,
                List.of(new Term(LocalDate.parse("2026-12-01"), null,
                        List.of(new RentComponent(RentComponentType.BASE_RENT, new BigDecimal("700.00"), null)))),
                null, jurisdiction, rule);
    }
}
