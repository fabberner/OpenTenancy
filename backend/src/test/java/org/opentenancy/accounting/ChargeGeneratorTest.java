package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.tenancy.LeaseBilling;
import org.opentenancy.tenancy.LeaseBilling.Term;
import org.opentenancy.tenancy.RentComponent;
import org.opentenancy.tenancy.RentComponentType;
import org.junit.jupiter.api.Test;

/** Charges of a lease with the hand-calculated examples of requirement 007. */
class ChargeGeneratorTest {

    private static final RentComponentType BASE = RentComponentType.BASE_RENT;
    private static final RentComponentType PREPAYMENT = RentComponentType.UTILITY_PREPAYMENT;

    @Test
    void moveInDuringTheMonthIsChargedForTheDaysCovered() {
        // February 2027 has 28 days, 17 to 28 are 12 days: 750.00 × 12 ÷ 28 = 321.428… → 321.43;
        // 200.00 × 12 ÷ 28 = 85.714… → 85.71. Due on the third working day (3 Feb), but not before the start.
        LeaseBilling lease = lease("2027-02-17", null, null, term("2027-02-17", null, "750.00", "200.00"));

        List<TargetCharge> charges = ChargeGenerator.targets(lease, null, YearMonth.of(2027, 2));

        assertThat(charges).containsExactly(
                rent(BASE, "2027-02-17", "2027-02-28", "321.43", "2027-02-17"),
                rent(PREPAYMENT, "2027-02-17", "2027-02-28", "85.71", "2027-02-17"));
    }

    @Test
    void wholeMonthsKeepTheExactAmountAndAreDueOnTheThirdWorkingDay() {
        LeaseBilling lease = lease("2027-01-01", null, null, term("2027-01-01", null, "750.00", "200.00"));

        List<TargetCharge> charges = ChargeGenerator.targets(lease, null, YearMonth.of(2027, 3));

        assertThat(charges).filteredOn(c -> c.rentComponentType() == BASE)
                .extracting(TargetCharge::amount, TargetCharge::dueDate)
                .containsExactly(
                        tuple(new BigDecimal("750.00"), LocalDate.of(2027, 1, 6)),
                        tuple(new BigDecimal("750.00"), LocalDate.of(2027, 2, 3)),
                        tuple(new BigDecimal("750.00"), LocalDate.of(2027, 3, 3)));
    }

    @Test
    void outsideGermanyTheRentIsDueOnTheFirstOfTheMonth() {
        // Requirement 064, decision 198: no German working-day rule for a property in Austria.
        LeaseBilling german = lease("2027-01-01", null, null, term("2027-01-01", null, "750.00", "200.00"));
        LeaseBilling lease = new LeaseBilling(1, german.startDate(), null, german.terms(), null,
                org.opentenancy.jurisdiction.Jurisdiction.AT);

        List<TargetCharge> charges = ChargeGenerator.targets(lease, null, YearMonth.of(2027, 2));

        assertThat(charges).filteredOn(c -> c.rentComponentType() == BASE).extracting(TargetCharge::dueDate)
                .containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 1));
    }

    @Test
    void rentChangeDuringTheMonthAddsBothParts() {
        // June 2027 has 30 days: 800.00 × 15 ÷ 30 = 400.00 plus 830.00 × 15 ÷ 30 = 415.00 = 815.00.
        LeaseBilling lease = lease("2027-01-01", null, null,
                term("2027-01-01", "2027-06-15", "800.00", "150.00"),
                term("2027-06-16", null, "830.00", "150.00"));

        List<TargetCharge> june = ChargeGenerator.targets(lease, null, YearMonth.of(2027, 6)).stream()
                .filter(c -> YearMonth.from(c.periodFrom()).equals(YearMonth.of(2027, 6))).toList();

        assertThat(june).containsExactly(
                rent(BASE, "2027-06-01", "2027-06-30", "815.00", "2027-06-03"),
                rent(PREPAYMENT, "2027-06-01", "2027-06-30", "150.00", "2027-06-03"));
    }

    @Test
    void endDuringTheMonthAndLeapYear() {
        // Ends 15 March 2027: 750.00 × 15 ÷ 31 = 362.903… → 362.90. Nothing after the end month.
        LeaseBilling ending = lease("2027-01-01", "2027-03-15", null, term("2027-01-01", null, "750.00"));
        assertThat(ChargeGenerator.targets(ending, null, YearMonth.of(2027, 6))).last()
                .isEqualTo(rent(BASE, "2027-03-01", "2027-03-15", "362.90", "2027-03-03"));
        assertThat(ChargeGenerator.targets(ending, null, YearMonth.of(2027, 6))).hasSize(3);

        // Move-in on 15 February 2028 (29 days), 15 days covered: 750.00 × 15 ÷ 29 = 387.931… → 387.93.
        LeaseBilling leap = lease("2028-02-15", null, null, term("2028-02-15", null, "750.00"));
        assertThat(ChargeGenerator.targets(leap, null, YearMonth.of(2028, 2)))
                .containsExactly(rent(BASE, "2028-02-15", "2028-02-29", "387.93", "2028-02-15"));

        // Ending on the last day of the month is a whole month; due Thu 1, Fri 2, Mon 5 April.
        LeaseBilling lastDay = lease("2027-04-01", "2027-04-30", null, term("2027-04-01", null, "750.00"));
        assertThat(ChargeGenerator.targets(lastDay, null, YearMonth.of(2027, 4)))
                .containsExactly(rent(BASE, "2027-04-01", "2027-04-30", "750.00", "2027-04-05"));
    }

    @Test
    void depositIsDueOnTheStartDate() {
        LeaseBilling lease = lease("2027-02-17", null, "2250.00", term("2027-02-17", null, "750.00"));

        assertThat(ChargeGenerator.targets(lease, null, YearMonth.of(2027, 2))).contains(new TargetCharge(
                ChargeType.DEPOSIT, null, LocalDate.of(2027, 2, 17), LocalDate.of(2027, 2, 17),
                new BigDecimal("2250.00"), LocalDate.of(2027, 2, 17), null));
        // A future lease gets nothing yet.
        assertThat(ChargeGenerator.targets(lease, null, YearMonth.of(2027, 1))).isEmpty();
    }

    @Test
    void nothingBeforeTheAccountingStart() {
        // A lease since 2019 recorded with accounting start October 2026: only October and November, no deposit.
        LeaseBilling lease = lease("2019-04-01", null, "2340.00", term("2019-04-01", null, "780.00"));

        assertThat(ChargeGenerator.targets(lease, YearMonth.of(2026, 10), YearMonth.of(2026, 11)))
                .extracting(TargetCharge::type, TargetCharge::periodFrom)
                .containsExactly(
                        tuple(ChargeType.RENT, LocalDate.of(2026, 10, 1)),
                        tuple(ChargeType.RENT, LocalDate.of(2026, 11, 1)));
    }

    @Test
    void otherComponentsAreChargedTogetherWithTheirDescriptions() {
        LeaseBilling lease = lease("2027-01-01", null, null, new Term(LocalDate.of(2027, 1, 1), null, List.of(
                new RentComponent(BASE, new BigDecimal("700.00"), null),
                new RentComponent(RentComponentType.OTHER, new BigDecimal("25.00"), "Garten"),
                new RentComponent(RentComponentType.OTHER, new BigDecimal("10.00"), "Keller"))));

        assertThat(ChargeGenerator.targets(lease, null, YearMonth.of(2027, 1)))
                .filteredOn(c -> c.rentComponentType() == RentComponentType.OTHER)
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.amount()).isEqualByComparingTo("35.00");
                    assertThat(c.description()).isEqualTo("Garten, Keller");
                });
    }

    @Test
    void agreedPrepaymentsOfMonthsBeforeTheAccountingStart() {
        // Move-in on 17 February 2027 with base rent 750.00 and prepayment 200.00; accounting start 1 June 2027.
        LeaseBilling lease = lease("2027-02-17", null, null, term("2027-02-17", null, "750.00", "200.00"));

        // February 200.00 × 12 ÷ 28 = 85.71, March to May 3 × 200.00 = 600.00: 685.71.
        assertThat(ChargeGenerator.agreedPrepayments(lease, LocalDate.parse("2027-01-01"),
                LocalDate.parse("2027-05-31"), Set.of())).isEqualByComparingTo("685.71");
        // March is already charged: it is not counted twice.
        assertThat(ChargeGenerator.agreedPrepayments(lease, LocalDate.parse("2027-01-01"),
                LocalDate.parse("2027-05-31"),
                Set.of(new TargetCharge.Key(ChargeType.RENT, PREPAYMENT, YearMonth.of(2027, 3)))))
                .isEqualByComparingTo("485.71");
        // The accounting start before the period: nothing to add.
        assertThat(ChargeGenerator.agreedPrepayments(lease, LocalDate.parse("2027-01-01"),
                LocalDate.parse("2026-12-31"), Set.of())).isZero();
    }

    @Test
    void depositInInstalmentsWithTheSecondAndThirdRent() {
        // Requirement 072: 2,040.00 in 3 instalments from 01.02.2027; March and April at the rent due date, the third
        // working day: Wednesday 03.03. and Monday 05.04. (Thursday 01.04., Friday 02.04., then the weekend).
        LeaseBilling lease = new LeaseBilling(1, LocalDate.parse("2027-02-01"), null,
                List.of(term("2027-02-01", null, "680.00")), new BigDecimal("2040.00"), Jurisdiction.DE, null, 3);

        List<TargetCharge> deposits = ChargeGenerator.targets(lease, null, YearMonth.of(2027, 6)).stream()
                .filter(t -> t.type() == ChargeType.DEPOSIT).toList();

        assertThat(deposits).extracting(TargetCharge::amount).extracting(BigDecimal::toPlainString)
                .containsExactly("680.00", "680.00", "680.00");
        assertThat(deposits).extracting(TargetCharge::dueDate).containsExactly(LocalDate.of(2027, 2, 1),
                LocalDate.of(2027, 3, 3), LocalDate.of(2027, 4, 5));
        assertThat(deposits).extracting(TargetCharge::description).containsExactly("1/3", "2/3", "3/3");
        // Later instalments appear in their month.
        assertThat(ChargeGenerator.targets(lease, null, YearMonth.of(2027, 2)).stream()
                .filter(t -> t.type() == ChargeType.DEPOSIT)).hasSize(1);
    }

    private static LeaseBilling lease(String start, String end, String deposit, Term... terms) {
        return new LeaseBilling(1, LocalDate.parse(start), end == null ? null : LocalDate.parse(end),
                List.of(terms), deposit == null ? null : new BigDecimal(deposit));
    }

    private static Term term(String from, String to, String baseRent) {
        return new Term(LocalDate.parse(from), to == null ? null : LocalDate.parse(to),
                List.of(new RentComponent(BASE, new BigDecimal(baseRent), null)));
    }

    private static Term term(String from, String to, String baseRent, String prepayment) {
        return new Term(LocalDate.parse(from), to == null ? null : LocalDate.parse(to), List.of(
                new RentComponent(BASE, new BigDecimal(baseRent), null),
                new RentComponent(PREPAYMENT, new BigDecimal(prepayment), null)));
    }

    private static TargetCharge rent(RentComponentType type, String from, String to, String amount, String due) {
        return new TargetCharge(ChargeType.RENT, type, LocalDate.parse(from), LocalDate.parse(to),
                new BigDecimal(amount), LocalDate.parse(due), null);
    }
}
