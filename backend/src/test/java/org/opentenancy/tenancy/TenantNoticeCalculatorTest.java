package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.tenancy.TenantNoticeCalculator.Basis;
import org.opentenancy.tenancy.TenantNoticeCalculator.Notice;
import org.junit.jupiter.api.Test;

/** The hand examples of requirement 171 (§ 573c BGB; not legal advice). */
class TenantNoticeCalculatorTest {

    private static Notice residential(String receivedOn) {
        return TenantNoticeCalculator.calculate(LocalDate.parse(receivedOn), false, null, false, false);
    }

    @Test
    void receivedByTheThirdWorkingDayEndsWithTheSecondFollowingMonth() {
        // December 2026: Tue 1, Wed 2, Thu 3 → deadline Thu 3 Dec.
        Notice notice = residential("2026-12-02");
        assertThat(notice.deadline()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(notice.inTime()).isTrue();
        assertThat(notice.endDate()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(notice.basis()).isEqualTo(Basis.RESIDENTIAL);
    }

    @Test
    void receivedLaterEndsOneMonthLater() {
        Notice notice = residential("2026-12-04");
        assertThat(notice.inTime()).isFalse();
        assertThat(notice.endDate()).isEqualTo(LocalDate.of(2027, 3, 31));
    }

    @Test
    void holidaysDoNotCount() {
        // October 2026: Thu 1, Fri 2, Sat 3 is German Unity Day → Mon 5 is the third working day.
        assertThat(TenantNoticeCalculator.deadline(YearMonth.of(2026, 10))).isEqualTo(LocalDate.of(2026, 10, 5));
        assertThat(residential("2026-10-05").endDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(residential("2026-10-06").endDate()).isEqualTo(LocalDate.of(2027, 1, 31));
    }

    @Test
    void aSaturdayDeadlineMovesToTheNextWorkingDay() {
        // July 2027: Thu 1, Fri 2, Sat 3 → the deadline moves to Mon 5 (§ 193 BGB).
        assertThat(TenantNoticeCalculator.deadline(YearMonth.of(2027, 7))).isEqualTo(LocalDate.of(2027, 7, 5));
        assertThat(residential("2027-07-05").endDate()).isEqualTo(LocalDate.of(2027, 9, 30));
    }

    @Test
    void saturdaysCountAsWorkingDays() {
        // August 2026: Sat 1, Mon 3, Tue 4 → deadline Tue 4 Aug.
        assertThat(TenantNoticeCalculator.deadline(YearMonth.of(2026, 8))).isEqualTo(LocalDate.of(2026, 8, 4));
        assertThat(residential("2026-08-04").endDate()).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(residential("2026-08-05").endDate()).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void aShorterAgreedPeriodApplies_aLongerOneDoesNot() {
        Notice shorter = TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), false, 1, false, false);
        assertThat(shorter.endDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(shorter.basis()).isEqualTo(Basis.RESIDENTIAL_AGREED);
        Notice longer = TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), false, 6, false, false);
        assertThat(longer.endDate()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(longer.basis()).isEqualTo(Basis.RESIDENTIAL);
    }

    @Test
    void commercialLeasesUseTheAgreedPeriodOrNone() {
        Notice agreed = TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), true, 6, false, false);
        assertThat(agreed.endDate()).isEqualTo(LocalDate.of(2027, 5, 31));
        assertThat(agreed.basis()).isEqualTo(Basis.COMMERCIAL_AGREED);
        Notice unknown = TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), true, null, false, false);
        assertThat(unknown.endDate()).isNull();
        assertThat(unknown.basis()).isEqualTo(Basis.COMMERCIAL_UNKNOWN);
    }

    @Test
    void noSuggestionForAFixedTermOrAWaiver() {
        assertThat(TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), false, null, true, false).endDate())
                .isNull();
        assertThat(TenantNoticeCalculator.calculate(LocalDate.of(2026, 12, 2), false, null, false, true).basis())
                .isEqualTo(Basis.WAIVER);
    }
}
