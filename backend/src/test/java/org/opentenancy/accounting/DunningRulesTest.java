package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.accounting.DunningRules.LastNotice;
import org.opentenancy.accounting.DunningRules.Overdue;
import org.opentenancy.accounting.DunningRules.Policy;
import org.junit.jupiter.api.Test;

/** Dunning proposals and the termination hint with hand-calculated examples (requirement 009). */
class DunningRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 20);
    private static final Policy POLICY = new Policy(new BigDecimal("10.00"), 5);
    private static final BigDecimal RENT = new BigDecimal("950.00");

    @Test
    void proposesLevelOneAfterTheGraceDaysAboveTheMinimum() {
        // Due on 3 March, grace 5 days: no proposal up to and including 8 March, from 9 March on level 1.
        List<Overdue> march = List.of(rent(1, "2027-03-03", "2027-03-01", "950.00"));

        assertThat(DunningRules.proposedLevel(march, POLICY, null, LocalDate.of(2027, 3, 8))).isZero();
        assertThat(DunningRules.proposedLevel(march, POLICY, null, LocalDate.of(2027, 3, 9))).isEqualTo(1);
        assertThat(DunningRules.proposedLevel(List.of(rent(1, "2027-03-03", "2027-03-01", "9.99")), POLICY, null,
                TODAY)).isZero();
        assertThat(DunningRules.proposedLevel(List.of(), POLICY, null, TODAY)).isZero();
    }

    @Test
    void nextLevelOnlyAfterTheDeadlineAndNotBeyondTheFinalLevel() {
        List<Overdue> overdue = List.of(rent(1, "2027-02-03", "2027-02-01", "950.00"));

        assertThat(DunningRules.proposedLevel(overdue, POLICY, new LastNotice(1, TODAY, false), TODAY)).isZero();
        assertThat(DunningRules.proposedLevel(overdue, POLICY, new LastNotice(1, TODAY.minusDays(1), false), TODAY))
                .isEqualTo(2);
        assertThat(DunningRules.proposedLevel(overdue, POLICY, new LastNotice(3, TODAY.minusDays(30), false), TODAY))
                .isZero();
        // Everything of the last notice was paid: a new arrear starts again at level 1.
        assertThat(DunningRules.proposedLevel(overdue, POLICY, new LastNotice(2, TODAY, true), TODAY)).isEqualTo(1);
    }

    @Test
    void terminationHintForTwoConsecutiveMonthsAboveOneMonthlyRent() {
        // Monthly rent 950.00: 951.00 behind from two consecutive months → hint; 900.00 → none.
        assertThat(DunningRules.relevantForTermination(List.of(
                rent(1, "2027-01-06", "2027-01-01", "500.00"),
                rent(2, "2027-02-03", "2027-02-01", "451.00")), RENT)).isTrue();
        assertThat(DunningRules.relevantForTermination(List.of(
                rent(1, "2027-01-06", "2027-01-01", "450.00"),
                rent(2, "2027-02-03", "2027-02-01", "450.00")), RENT)).isFalse();
        // Not consecutive (January and March): no hint by this rule.
        assertThat(DunningRules.relevantForTermination(List.of(
                rent(1, "2027-01-06", "2027-01-01", "600.00"),
                rent(3, "2027-03-03", "2027-03-01", "600.00")), RENT)).isFalse();
    }

    @Test
    void terminationHintForTwoMonthlyRentsOverMoreThanTwoDueDates() {
        // 1,900.00 spread over five months (380.00 each) → hint; 1,899.99 → none.
        assertThat(DunningRules.relevantForTermination(spread("380.00", "380.00"), RENT)).isTrue();
        assertThat(DunningRules.relevantForTermination(spread("380.00", "379.99"), RENT)).isFalse();
        // Deposits and fees do not count.
        List<Overdue> other = List.of(new Overdue(9, ChargeType.DEPOSIT, LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 1), new BigDecimal("2850.00")));
        assertThat(DunningRules.relevantForTermination(other, RENT)).isFalse();
    }

    private static List<Overdue> spread(String amount, String last) {
        List<Overdue> overdue = new ArrayList<>();
        for (int month = 1; month <= 5; month++) {
            LocalDate start = LocalDate.of(2026, 9 + month - 1 > 12 ? month - 4 : 9 + month - 1, 1);
            if (9 + month - 1 > 12) {
                start = start.withYear(2027);
            }
            overdue.add(new Overdue(month, ChargeType.RENT, start.plusDays(2), start,
                    new BigDecimal(month == 5 ? last : amount)));
        }
        return overdue;
    }

    private static Overdue rent(long id, String due, String period, String open) {
        return new Overdue(id, ChargeType.RENT, LocalDate.parse(due), LocalDate.parse(period), new BigDecimal(open));
    }
}
