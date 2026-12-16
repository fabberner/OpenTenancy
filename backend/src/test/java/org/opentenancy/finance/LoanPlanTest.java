package org.opentenancy.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.finance.LoanPlan.Event;
import org.opentenancy.finance.LoanPlan.EventType;
import org.opentenancy.finance.LoanPlan.Line;
import org.opentenancy.finance.LoanPlan.Terms;
import org.opentenancy.finance.LoanPlan.Type;
import org.opentenancy.finance.LoanPlan.Year;
import org.junit.jupiter.api.Test;

/**
 * The example of requirement 070, calculated by hand: 200,000.00 € at 3.600 % paid out on 1 January 2026, first
 * instalment on 1 February 2026, annuity 1,000.00 € a month; a special repayment of 10,000.00 € on 1 July 2026 and
 * 4.000 % from 1 January 2027.
 */
class LoanPlanTest {

    private static final Terms ANNUITY = new Terms(Type.ANNUITY, new BigDecimal("200000.00"), date("2026-01-01"),
            new BigDecimal("3.600"), new BigDecimal("1000.00"), null, date("2026-02-01"), null);
    private static final List<Event> EVENTS = List.of(
            new Event(date("2026-07-01"), EventType.SPECIAL_REPAYMENT, new BigDecimal("10000.00"), null, null),
            new Event(date("2027-01-01"), EventType.RATE_CHANGE, null, new BigDecimal("4.000"), null));

    @Test
    void annuityInterestAndRepaymentPerMonth() {
        List<Line> plan = LoanPlan.plan(ANNUITY, List.of());

        // January: 200,000.00 × 3.6 % ÷ 12 = 600.00 interest, 400.00 repayment.
        assertThat(plan.getFirst()).extracting(Line::interest, Line::repayment, Line::remainingDebt)
                .containsExactly(new BigDecimal("600.00"), new BigDecimal("400.00"), new BigDecimal("199600.00"));
        // February: 199,600.00 × 0.003 = 598.80 interest, 401.20 repayment.
        assertThat(plan.get(1)).extracting(Line::interest, Line::repayment, Line::remainingDebt)
                .containsExactly(new BigDecimal("598.80"), new BigDecimal("401.20"), new BigDecimal("199198.80"));
        assertThat(plan.getLast().remainingDebt()).isEqualByComparingTo("0.00");
    }

    @Test
    void specialRepaymentAndNewRate() {
        List<Line> plan = LoanPlan.plan(ANNUITY, EVENTS);

        // After the instalment of 1 July the debt is 197,581.93; minus 10,000.00 = 187,581.93 × 0.003 = 562.75.
        Line august = plan.get(6);
        assertThat(august.dueDate()).isEqualTo(date("2026-08-01"));
        assertThat(august.specialRepayment()).isEqualByComparingTo("10000.00");
        assertThat(august.interest()).isEqualByComparingTo("562.75");
        assertThat(august.remainingDebt()).isEqualByComparingTo("187144.68");
        // From 1 January 2027 at 4 %: 184,938.66 × 0.04 ÷ 12 = 616.46.
        Line february2027 = plan.get(12);
        assertThat(february2027.dueDate()).isEqualTo(date("2027-02-01"));
        assertThat(february2027.interest()).isEqualByComparingTo("616.46");
    }

    @Test
    void yearlySumsForTheTaxOverview() {
        Year first = LoanPlan.years(ANNUITY, LoanPlan.plan(ANNUITY, EVENTS)).getFirst();

        // Instalments of February to December 2026: interest 6,382.51; repayment including the special repayment
        // 200,000.00 − 185,382.51 = 14,617.49.
        assertThat(first.year()).isEqualTo(2026);
        assertThat(first.interest()).isEqualByComparingTo("6382.51");
        assertThat(first.repayment()).isEqualByComparingTo("14617.49");
        assertThat(first.debtAtYearEnd()).isEqualByComparingTo("185382.51");
    }

    @Test
    void repaymentAndBulletLoans() {
        Terms repayment = new Terms(Type.REPAYMENT, new BigDecimal("12000.00"), date("2026-01-01"),
                new BigDecimal("6.000"), null, new BigDecimal("1000.00"), date("2026-02-01"), null);
        List<Line> plan = LoanPlan.plan(repayment, List.of());
        // 12,000.00 × 0.5 % = 60.00 interest plus 1,000.00; twelve instalments.
        assertThat(plan.getFirst().payment()).isEqualByComparingTo("1060.00");
        assertThat(plan).hasSize(12);

        Terms bullet = new Terms(Type.BULLET, new BigDecimal("100000.00"), date("2026-01-01"),
                new BigDecimal("3.000"), null, null, date("2026-02-01"), date("2026-12-31"));
        List<Line> interestOnly = LoanPlan.plan(bullet, List.of());
        assertThat(interestOnly.getFirst().payment()).isEqualByComparingTo("250.00");
        assertThat(interestOnly.getLast().repayment()).isEqualByComparingTo("100000.00");
        assertThat(interestOnly.getLast().dueDate()).isEqualTo(date("2026-12-01"));
    }

    @Test
    void payoutInTheMiddleOfAMonthPaysInterestByDays() {
        Terms terms = new Terms(Type.ANNUITY, new BigDecimal("200000.00"), date("2026-01-15"),
                new BigDecimal("3.600"), new BigDecimal("1000.00"), null, date("2026-02-01"), null);

        // 17 days: 200,000.00 × 3.6 % × 17 ÷ 360 = 340.00.
        assertThat(LoanPlan.plan(terms, List.of()).getFirst().interest()).isEqualByComparingTo("340.00");
    }

    @Test
    void debtCorrectionSetsTheDebt() {
        List<Line> plan = LoanPlan.plan(ANNUITY, List.of(
                new Event(date("2026-03-01"), EventType.DEBT_CORRECTION, new BigDecimal("199000.00"), null, null)));

        // The period from 1 March starts with 199,000.00: 597.00 interest.
        assertThat(plan.get(2).interest()).isEqualByComparingTo("597.00");
    }

    @Test
    void debtAtTheEndOfTheFixedInterest() {
        // Requirement 214, L33: fixed until 31.03.2026; the last instalment on or before it is the one of 01.03.
        // 01.02.: 200,000.00 × 3.6 % ÷ 12 = 600.00 interest, 400.00 repayment, debt 199,600.00.
        // 01.03.: 199,600.00 × 3.6 % ÷ 12 = 598.80 interest, 401.20 repayment, debt 199,198.80.
        List<Line> plan = LoanPlan.plan(ANNUITY, List.of());

        assertThat(LoanPlan.debtAt(ANNUITY, plan, date("2026-03-31"))).isEqualByComparingTo("199198.80");
        assertThat(LoanPlan.debtAt(ANNUITY, plan, date("2026-01-31"))).isEqualByComparingTo("200000.00");
        assertThat(LoanPlan.repaid(plan)).isTrue();
    }

    @Test
    void anInstalmentBelowTheInterestNeverRepaysTheLoan() {
        // 7.000 % from 01.03.2026: 199,198.80 × 7 % ÷ 12 = 1,161.993 → 1,161.99 > 1,000.00, repayment 0.00.
        List<Line> plan = LoanPlan.plan(ANNUITY, List.of(
                new Event(date("2026-03-01"), EventType.RATE_CHANGE, null, new BigDecimal("7.000"), null)));

        Line april = plan.get(2);
        assertThat(april.dueDate()).isEqualTo(date("2026-04-01"));
        assertThat(april.interest()).isEqualByComparingTo("1161.99");
        assertThat(april.repayment()).isEqualByComparingTo("0.00");
        assertThat(april.remainingDebt()).isEqualByComparingTo("199198.80");
        assertThat(plan).hasSize(600);
        assertThat(plan.getLast().remainingDebt()).isEqualByComparingTo("199198.80");
        assertThat(LoanPlan.repaid(plan)).isFalse();
    }

    @Test
    void aLoanRepaidBeforeTheEndOfTheFixedInterestLeavesNoDebt() {
        // 10,000.00 at 3.600 %, instalment 5,100.00: 01.02. interest 30.00, repayment 5,070.00, debt 4,930.00;
        // 01.03. interest 4,930.00 × 0.003 = 14.79, repayment 4,930.00, debt 0.00.
        Terms terms = new Terms(Type.ANNUITY, new BigDecimal("10000.00"), date("2026-01-01"),
                new BigDecimal("3.600"), new BigDecimal("5100.00"), null, date("2026-02-01"), null);
        List<Line> plan = LoanPlan.plan(terms, List.of());

        assertThat(plan).extracting(Line::interest, Line::repayment, Line::remainingDebt).containsExactly(
                tuple(new BigDecimal("30.00"), new BigDecimal("5070.00"),
                        new BigDecimal("4930.00")),
                tuple(new BigDecimal("14.79"), new BigDecimal("4930.00"),
                        new BigDecimal("0.00")));
        assertThat(LoanPlan.debtAt(terms, plan, date("2026-12-31"))).isEqualByComparingTo("0.00");
        assertThat(LoanPlan.repaid(plan)).isTrue();
    }

    private static LocalDate date(String value) {
        return LocalDate.parse(value);
    }
}
