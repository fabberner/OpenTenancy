package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.opentenancy.property.ContractTerms.NoticeTo;
import org.opentenancy.property.ContractTerms.NoticeUnit;
import org.opentenancy.property.ContractTerms.PossibleEnd;
import org.junit.jupiter.api.Test;

/** Hand examples of requirement 174 ("Rules for terms and notice"). */
class ContractTermsTest {

    private static LocalDate d(int year, int month, int day) {
        return LocalDate.of(year, month, day);
    }

    @Test
    void minimumTermWithRenewalMovesToTheNextTermAfterTheLastDayOfNotice() {
        ContractTerms terms = new ContractTerms(d(2026, 1, 1), null, 24, 12, 3, NoticeUnit.MONTHS, NoticeTo.TERM);
        assertThat(terms.nextEnd(d(2027, 9, 30))).isEqualTo(new PossibleEnd(d(2027, 12, 31), d(2027, 9, 30)));
        assertThat(terms.nextEnd(d(2027, 10, 1))).isEqualTo(new PossibleEnd(d(2028, 12, 31), d(2028, 9, 30)));
        assertThat(terms.endWithoutNotice()).isNull();
    }

    @Test
    void noticeToTheEndOfAQuarterNeedsTheFullNoticePeriod() {
        ContractTerms terms = new ContractTerms(d(2026, 3, 15), null, null, 0, 6, NoticeUnit.WEEKS,
                NoticeTo.QUARTER);
        // 31 Dec 2026 is only 30 days away from 1 Dec 2026.
        assertThat(terms.nextEnd(d(2026, 12, 1))).isEqualTo(new PossibleEnd(d(2027, 3, 31), d(2027, 2, 17)));
        assertThat(terms.nextEnd(d(2026, 11, 19))).isEqualTo(new PossibleEnd(d(2026, 12, 31), d(2026, 11, 19)));
    }

    @Test
    void aMinimumTermWithoutRenewalEndsByItself() {
        ContractTerms terms = new ContractTerms(d(2025, 4, 1), null, 12, 0, 1, NoticeUnit.MONTHS, NoticeTo.TERM);
        assertThat(terms.endWithoutNotice()).isEqualTo(d(2026, 3, 31));
        assertThat(terms.nextEnd(d(2025, 12, 1))).isNull();
    }

    @Test
    void aFixedEndNeedsNoNotice() {
        ContractTerms terms = new ContractTerms(d(2025, 7, 1), d(2027, 6, 30), null, 0, null, null, null);
        assertThat(terms.endWithoutNotice()).isEqualTo(d(2027, 6, 30));
        assertThat(terms.nextEnd(d(2026, 1, 1))).isNull();
    }

    @Test
    void indefiniteToTheEndOfTheTermEndsAfterTheNoticePeriodFromAnyDay() {
        ContractTerms terms = new ContractTerms(d(2024, 1, 1), null, null, 0, 3, NoticeUnit.MONTHS, NoticeTo.TERM);
        assertThat(terms.nextEnd(d(2026, 12, 6))).isEqualTo(new PossibleEnd(d(2027, 3, 6), null));
    }

    @Test
    void noticeToTheEndOfAMonthAndAYear() {
        ContractTerms monthly = new ContractTerms(d(2024, 1, 1), null, null, 0, 1, NoticeUnit.MONTHS,
                NoticeTo.MONTH);
        assertThat(monthly.nextEnd(d(2026, 12, 6))).isEqualTo(new PossibleEnd(d(2027, 1, 31), d(2026, 12, 31)));
        ContractTerms yearly = new ContractTerms(d(2024, 1, 1), null, null, 0, 3, NoticeUnit.MONTHS, NoticeTo.YEAR);
        assertThat(yearly.nextEnd(d(2026, 9, 30))).isEqualTo(new PossibleEnd(d(2026, 12, 31), d(2026, 9, 30)));
        assertThat(yearly.nextEnd(d(2026, 10, 1))).isEqualTo(new PossibleEnd(d(2027, 12, 31), d(2027, 9, 30)));
    }

    @Test
    void withoutNoticePeriodTheTermEndIsTheLastDay() {
        ContractTerms terms = new ContractTerms(d(2026, 1, 1), null, 12, 12, null, null, null);
        assertThat(terms.nextEnd(d(2026, 6, 1))).isEqualTo(new PossibleEnd(d(2026, 12, 31), d(2026, 12, 31)));
    }
}
