package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.tenancy.SubsidyCheck.Facts;
import org.opentenancy.tenancy.SubsidyCheck.SubsidizedUnit;
import org.opentenancy.tenancy.SubsidyCheck.Warning;
import org.opentenancy.tenancy.SubsidyCheck.Wbs;
import org.junit.jupiter.api.Test;

/**
 * The reference example of `phase-8.md`: Lindenhof WE 02, subsidized until 31.12.2031, 2.5 rooms, 58.25 m²; lease with
 * contract date 15.03.2027, start 01.04.2027, two persons.
 */
class SubsidyCheckTest {

    private static final SubsidizedUnit WE_02 = new SubsidizedUnit(new BigDecimal("2.5"), new BigDecimal("58.25"),
            date("2031-12-31"));
    private static final LocalDate CONTRACT = date("2027-03-15");
    private static final LocalDate START = date("2027-04-01");

    private static List<Warning> check(List<Wbs> wbs, boolean exempted) {
        return SubsidyCheck.check(new Facts(List.of(WE_02), CONTRACT, START, 2, wbs, exempted));
    }

    @Test
    void caseA_aFittingWbsGivesNoWarning() {
        Wbs a = new Wbs(date("2027-01-15"), date("2028-01-14"), 2, new BigDecimal("3"), new BigDecimal("60"));
        assertThat(check(List.of(a), false)).isEmpty();
    }

    @Test
    void caseB_aWbsExpiredBeforeTheContractDate() {
        Wbs b = new Wbs(date("2026-01-15"), date("2027-01-14"), 2, null, null);
        assertThat(check(List.of(b), false)).containsExactly(Warning.WBS_NOT_VALID);
    }

    @Test
    void caseC_householdTooSmallAndUnitTooLarge() {
        Wbs c = new Wbs(date("2027-01-15"), date("2028-01-14"), 1, new BigDecimal("2"), new BigDecimal("50"));
        assertThat(check(List.of(c), false)).containsExactly(Warning.WBS_HOUSEHOLD_TOO_SMALL,
                Warning.WBS_UNIT_TOO_LARGE);
    }

    @Test
    void caseD_anExemptionRemovesTheWarnings() {
        assertThat(check(List.of(), true)).isEmpty();
    }

    @Test
    void caseE_noWbs() {
        assertThat(check(List.of(), false)).containsExactly(Warning.WBS_MISSING);
    }

    @Test
    void oneFittingWbsOfAnyPartyIsEnoughAndUnstatedLimitsAreNotChecked() {
        Wbs small = new Wbs(null, date("2028-01-14"), 1, null, null);
        Wbs fitting = new Wbs(null, date("2028-01-14"), 3, null, null);
        assertThat(check(List.of(small, fitting), false)).isEmpty();
        assertThat(check(List.of(small), false)).containsExactly(Warning.WBS_HOUSEHOLD_TOO_SMALL);
    }

    @Test
    void leasesThatStartAfterTheBindingAreNotChecked() {
        SubsidizedUnit ended = new SubsidizedUnit(null, null, date("2027-03-31"));
        assertThat(SubsidyCheck.check(new Facts(List.of(ended), CONTRACT, START, 2, List.of(), false))).isEmpty();
        assertThat(SubsidyCheck.check(new Facts(List.of(), CONTRACT, START, 2, List.of(), false))).isEmpty();
    }

    private static LocalDate date(String iso) {
        return LocalDate.parse(iso);
    }
}
