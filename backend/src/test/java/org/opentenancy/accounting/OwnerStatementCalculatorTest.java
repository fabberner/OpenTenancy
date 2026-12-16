package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.OwnerStatementCalculator.BillFact;
import org.opentenancy.accounting.OwnerStatementCalculator.FeeRule;
import org.opentenancy.accounting.OwnerStatementCalculator.HouseMoneyFact;
import org.opentenancy.accounting.OwnerStatementCalculator.IncomePart;
import org.opentenancy.accounting.OwnerStatementCalculator.Input;
import org.opentenancy.accounting.OwnerStatementCalculator.Item;
import org.opentenancy.accounting.OwnerStatementCalculator.Kind;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnerShare;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnershipFact;
import org.opentenancy.accounting.OwnerStatementCalculator.PaymentFact;
import org.opentenancy.accounting.OwnerStatementCalculator.PayoutFact;
import org.opentenancy.accounting.OwnerStatementCalculator.Result;
import org.opentenancy.accounting.OwnerStatementCalculator.Share;
import org.opentenancy.accounting.OwnerStatementCalculator.SourceType;
import org.opentenancy.accounting.OwnerStatementCalculator.UnitFact;
import org.junit.jupiter.api.Test;

/**
 * The hand-calculated reference example of {@code phase-5.md} ("Owner statement, first quarter 2027") and the edge
 * cases of requirement 023.
 */
class OwnerStatementCalculatorTest {

    private static final long A = 1;
    private static final long B = 2;
    private static final long C = 3;
    private static final long D = 4;
    private static final long E = 5;
    private static final long WE01 = 101;
    private static final long WE02 = 102;
    private static final long WE03 = 103;
    private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 3, 31);

    private static final List<UnitFact> UNITS = List.of(new UnitFact(WE01, "APARTMENT", "WE 01"),
            new UnitFact(WE02, "APARTMENT", "WE 02"), new UnitFact(WE03, "APARTMENT", "WE 03"));
    private static final List<OwnershipFact> OWNERS = List.of(
            new OwnershipFact(A, null, 1, 2, LocalDate.of(2015, 1, 1), null),
            new OwnershipFact(B, null, 1, 2, LocalDate.of(2015, 1, 1), null),
            new OwnershipFact(C, WE03, 1, 1, null, null));
    private static final List<FeeRule> FEES = List.of(new FeeRule("APARTMENT", money("25.00"), LocalDate.of(2020, 1, 1)));

    @Test
    void referenceExampleOfTheFirstQuarter2027() {
        List<PaymentFact> payments = new ArrayList<>();
        long id = 1;
        for (int month = 1; month <= 3; month++) {
            LocalDate date = LocalDate.of(2027, month, 3);
            payments.add(rent(id++, date, 11, "M-000011", WE01, "800.00", "200.00"));
            payments.add(rent(id++, date, 12, "M-000012", WE02, "650.00", "150.00"));
            payments.add(rent(id++, date, 13, "M-000013", WE03, "700.00", "180.00"));
        }
        List<BillFact> bills = List.of(
                new BillFact(1, LocalDate.of(2027, 1, 15), null, 70, money("1190.00")),
                new BillFact(2, LocalDate.of(2027, 1, 31), null, 71, money("238.00")),
                new BillFact(3, LocalDate.of(2027, 2, 28), null, 71, money("238.00")),
                new BillFact(4, LocalDate.of(2027, 3, 31), null, 71, money("238.00")),
                new BillFact(5, LocalDate.of(2027, 2, 10), WE03, 72, money("297.50")));
        List<PayoutFact> payouts = List.of(
                new PayoutFact(901, LocalDate.of(2027, 3, 31), A, money("1500.00")),
                new PayoutFact(902, LocalDate.of(2027, 3, 31), B, money("1700.00")),
                new PayoutFact(903, LocalDate.of(2027, 3, 31), C, money("2200.00")));

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, OWNERS, UNITS, payments, bills,
                payouts, FEES, Map.of(A, money("120.00")), List.of(), List.of(), List.of(), List.of()));

        OwnerShare a = share(result, A);
        assertThat(a.openingBalance()).isEqualByComparingTo("120.00");
        assertThat(a.income()).isEqualByComparingTo("2700.00");
        assertThat(a.expenses()).isEqualByComparingTo("952.00");
        assertThat(a.managementFee()).isEqualByComparingTo("75.00");
        assertThat(a.managementFeeVat()).isEqualByComparingTo("14.25");
        assertThat(a.payouts()).isEqualByComparingTo("1500.00");
        assertThat(a.closingBalance()).isEqualByComparingTo("278.75");
        assertThat(share(result, B).closingBalance()).isEqualByComparingTo("-41.25");

        OwnerShare c = share(result, C);
        assertThat(c.income()).isEqualByComparingTo("2640.00");
        assertThat(c.expenses()).isEqualByComparingTo("297.50");
        assertThat(c.managementFee().add(c.managementFeeVat())).isEqualByComparingTo("89.25");
        assertThat(c.closingBalance()).isEqualByComparingTo("53.25");

        // Lines carry the total and the owner's part: WE 01 base rent 3 × 800.00, half of it for A.
        assertThat(a.lines()).anySatisfy(line -> {
            assertThat(line.kind()).isEqualTo(Kind.INCOME);
            assertThat(line.leaseId()).isEqualTo(11L);
            assertThat(line.category()).isEqualTo("BASE_RENT");
            assertThat(line.total()).isEqualByComparingTo("2400.00");
            assertThat(line.share()).isEqualByComparingTo("1200.00");
            assertThat(line.shareNumerator()).isEqualTo(1);
            assertThat(line.shareDenominator()).isEqualTo(2);
        });
        assertThat(a.lines()).anySatisfy(line -> {
            assertThat(line.kind()).isEqualTo(Kind.FEE);
            assertThat(line.unitCount()).isEqualTo(6);
            assertThat(line.total()).isEqualByComparingTo("150.00");
        });
        assertThat(result.warnings()).isEmpty();
        // Every payment, bill and payout is recorded for later corrections.
        assertThat(result.items()).filteredOn(i -> i.sourceType() == SourceType.PAYMENT).hasSize(15);
    }

    /**
     * Requirement 032 (decision 115): the reference quarter, assuming the property were a WEG and WE 03 owed 205.00
     * house money per month. Owner C: income 2,640.00 − expenses 297.50 − fees 89.25 = 2,253.25, minus house money
     * 3 × 205.00 = 615.00 → 1,638.25; after the payout of 2,200.00 the closing balance is −561.75.
     */
    @Test
    void houseMoneyOfALetWegUnitIsAnExpenseOfItsOwner() {
        List<PaymentFact> payments = new ArrayList<>();
        long id = 1;
        for (int month = 1; month <= 3; month++) {
            payments.add(rent(id++, LocalDate.of(2027, month, 3), 13, "M-000013", WE03, "700.00", "180.00"));
        }
        List<BillFact> bills = List.of(new BillFact(5, LocalDate.of(2027, 2, 10), WE03, 72, money("297.50")));
        List<HouseMoneyFact> houseMoney = List.of(
                new HouseMoneyFact(501, LocalDate.of(2027, 1, 5), WE03, money("205.00")),
                new HouseMoneyFact(502, LocalDate.of(2027, 2, 3), WE03, money("205.00")),
                new HouseMoneyFact(503, LocalDate.of(2027, 3, 3), WE03, money("205.00")));
        List<PayoutFact> payouts = List.of(new PayoutFact(903, LocalDate.of(2027, 3, 31), C, money("2200.00")));

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, OWNERS, UNITS, payments, bills,
                payouts, FEES, Map.of(), List.of(), List.of(), List.of(), List.of(), houseMoney));

        OwnerShare c = share(result, C);
        assertThat(c.income()).isEqualByComparingTo("2640.00");
        assertThat(c.expenses()).isEqualByComparingTo("912.50");
        assertThat(c.income().subtract(c.expenses()).subtract(c.managementFee()).subtract(c.managementFeeVat()))
                .isEqualByComparingTo("1638.25");
        assertThat(c.closingBalance()).isEqualByComparingTo("-561.75");
        assertThat(c.lines()).filteredOn(l -> l.kind() == Kind.HOUSE_MONEY).hasSize(3)
                .allSatisfy(l -> assertThat(l.share()).isEqualByComparingTo("205.00"));
        // House money is no item: finalized periods are not corrected for it.
        assertThat(result.items()).noneMatch(i -> i.sourceId() >= 501 && i.sourceId() <= 503
                && i.sourceType() != SourceType.PAYMENT);
        // The owners of the whole property do not bear the unit's house money.
        assertThat(share(result, A).lines()).noneMatch(l -> l.kind() == Kind.HOUSE_MONEY);
    }

    @Test
    void sharesOfOneThirdAndTwoThirdsAddUpExactly() {
        assertThat(OwnerStatementCalculator.split(money("3317.50"),
                List.of(new Share(A, 1, 3), new Share(B, 2, 3))))
                .containsExactlyInAnyOrderEntriesOf(Map.of(A, money("1105.83"), B, money("2211.67")));
        // The remainder goes to the first of equal shares.
        assertThat(OwnerStatementCalculator.split(money("100.00"),
                List.of(new Share(A, 1, 3), new Share(B, 1, 3), new Share(C, 1, 3))))
                .containsExactlyInAnyOrderEntriesOf(Map.of(A, money("33.34"), B, money("33.33"), C, money("33.33")));
        assertThat(OwnerStatementCalculator.split(money("-10.00"),
                List.of(new Share(A, 50, 100), new Share(B, 1, 2))))
                .containsExactlyInAnyOrderEntriesOf(Map.of(A, money("-5.00"), B, money("-5.00")));
    }

    @Test
    void anOwnerChangeDuringThePeriodSplitsByTheDateOfEachItem() {
        // A sells the half to E on 15 February.
        List<OwnershipFact> owners = List.of(
                new OwnershipFact(A, null, 1, 2, null, LocalDate.of(2027, 2, 14)),
                new OwnershipFact(E, null, 1, 2, LocalDate.of(2027, 2, 15), null),
                new OwnershipFact(B, null, 1, 2, null, null));
        List<PaymentFact> payments = List.of(
                rent(1, LocalDate.of(2027, 2, 3), 11, "M-000011", WE01, "800.00", "200.00"),
                rent(2, LocalDate.of(2027, 3, 3), 11, "M-000011", WE01, "800.00", "200.00"));

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, owners, UNITS.subList(0, 1), payments,
                List.of(), List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), List.of()));

        assertThat(share(result, A).income()).isEqualByComparingTo("500.00");
        assertThat(share(result, E).income()).isEqualByComparingTo("500.00");
        assertThat(share(result, B).income()).isEqualByComparingTo("1000.00");
    }

    @Test
    void aLeaseOfUnitsWithDifferentOwnersIsSplitByUnits() {
        List<OwnershipFact> owners = new ArrayList<>(OWNERS);
        owners.add(new OwnershipFact(D, 104L, 1, 1, null, null));
        List<UnitFact> units = List.of(new UnitFact(WE01, "APARTMENT", "WE 01"),
                new UnitFact(104, "GARAGE", "Garage 4"));
        PaymentFact payment = new PaymentFact(1, LocalDate.of(2027, 1, 3), 11, "M-000011", List.of(WE01, 104L),
                List.of(new IncomePart("BASE_RENT", money("900.01"))));

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, owners, units, List.of(payment),
                List.of(), List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), List.of()));

        assertThat(share(result, D).income()).isEqualByComparingTo("450.00");
        assertThat(share(result, A).income().add(share(result, B).income())).isEqualByComparingTo("450.01");
        assertThat(result.warnings()).extracting(OwnerStatementCalculator.Warning::code).containsExactly("LEASE_SPLIT");
    }

    @Test
    void laterChangesOfFinalizedPeriodsBecomeCorrections() {
        // Reported by the finalized fourth quarter of 2026: a payment of 1,000.00 and a bill of 238.00.
        List<Item> reported = List.of(
                new Item(SourceType.PAYMENT, 1, A, money("500.00")), new Item(SourceType.PAYMENT, 1, B, money("500.00")),
                new Item(SourceType.BILL, 7, A, money("-119.00")), new Item(SourceType.BILL, 7, B, money("-119.00")));
        // Since then: a late payment of 400.00 dated December was imported, the bill was voided, the reported payment
        // is unchanged.
        List<PaymentFact> earlier = List.of(
                rent(1, LocalDate.of(2026, 12, 3), 11, "M-000011", WE01, "800.00", "200.00"),
                new PaymentFact(2, LocalDate.of(2026, 12, 28), 11, "M-000011", List.of(WE01),
                        List.of(new IncomePart("CREDIT", money("400.00")))));

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, OWNERS, UNITS, List.of(), List.of(),
                List.of(), List.of(), Map.of(), earlier, List.of(), List.of(), reported));

        OwnerShare a = share(result, A);
        assertThat(a.corrections()).isEqualByComparingTo("319.00");
        assertThat(a.lines()).filteredOn(l -> l.kind() == Kind.CORRECTION).extracting(OwnerStatementCalculator.Line::share)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactlyInAnyOrder(money("200.00"), money("119.00"));
        assertThat(a.closingBalance()).isEqualByComparingTo("319.00");
        assertThat(result.items()).filteredOn(i -> i.sourceType() == SourceType.BILL)
                .extracting(Item::amount).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(money("119.00"), money("119.00"));
    }

    @Test
    void missingOwnersAndIncompleteSharesAreReported() {
        List<OwnershipFact> owners = List.of(new OwnershipFact(A, null, 1, 2, null, null));
        PaymentFact payment = rent(1, LocalDate.of(2027, 1, 3), 11, "M-000011", WE01, "800.00", "200.00");

        Result partial = OwnerStatementCalculator.calculate(new Input(FROM, TO, owners, UNITS.subList(0, 1),
                List.of(payment), List.of(), List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(),
                List.of()));
        Result none = OwnerStatementCalculator.calculate(new Input(FROM, TO, List.of(), UNITS.subList(0, 1),
                List.of(payment), List.of(), List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(),
                List.of()));

        // Shares are normalized: the only recorded owner gets everything, with a warning.
        assertThat(share(partial, A).income()).isEqualByComparingTo("1000.00");
        assertThat(partial.warnings()).extracting(OwnerStatementCalculator.Warning::code).containsExactly("OWNER_SHARES");
        assertThat(none.shares()).isEmpty();
        assertThat(none.warnings()).extracting(OwnerStatementCalculator.Warning::code).containsExactly("NO_OWNER");
    }

    /**
     * Requirement 213 (L2), statement Q1 2027: income 3 × (1,000.00 + 200.00) = 3,600.00, expenses 1,190.00. An open
     * incoming payment of 450.00 on 15.02.2027 and a bill of 20.03.2027 over 238.00 without payment become lines of
     * the check; the figures stay the same.
     */
    @Test
    void openPaymentsAndUnpaidBillsAreListedWithoutChangingTheFigures() {
        List<OwnershipFact> owners = List.of(new OwnershipFact(A, null, 1, 1, null, null));
        List<PaymentFact> payments = List.of(
                rent(1, LocalDate.of(2027, 1, 3), 11, "M-000011", WE01, "1000.00", "200.00"),
                rent(2, LocalDate.of(2027, 2, 3), 11, "M-000011", WE01, "1000.00", "200.00"),
                rent(3, LocalDate.of(2027, 3, 3), 11, "M-000011", WE01, "1000.00", "200.00"));
        List<BillFact> bills = List.of(new BillFact(1, LocalDate.of(2027, 1, 15), null, 70, money("1190.00")));

        Result without = OwnerStatementCalculator.calculate(new Input(FROM, TO, owners, UNITS.subList(0, 1),
                payments, bills, List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), List.of()));
        Result with = OwnerStatementCalculator.calculate(new Input(FROM, TO, owners, UNITS.subList(0, 1), payments,
                bills, List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new OwnerStatementCalculator.OpenPaymentFact(77, LocalDate.of(2027, 2, 15), money("450.00"),
                        PaymentDirection.IN)),
                List.of(new OwnerStatementCalculator.UnpaidBillFact(88, LocalDate.of(2027, 3, 20), money("238.00")))));

        assertThat(share(with, A).income()).isEqualByComparingTo("3600.00");
        assertThat(share(with, A).expenses()).isEqualByComparingTo("1190.00");
        assertThat(with.shares()).isEqualTo(without.shares());
        assertThat(with.items()).isEqualTo(without.items());
        assertThat(without.warnings()).isEmpty();
        assertThat(with.warnings()).containsExactly(
                new OwnerStatementCalculator.Warning("OPEN_PAYMENT",
                        Map.of("date", "2027-02-15", "amount", "450.00", "direction", "IN")),
                new OwnerStatementCalculator.Warning("UNPAID_BILL",
                        Map.of("date", "2027-03-20", "amount", "238.00", "billId", "88")));
    }

    /** At most 20 lines of each kind; the others are counted in one line (requirement 213). */
    @Test
    void moreThanTwentyOpenItemsAreCounted() {
        List<OwnerStatementCalculator.OpenPaymentFact> payments = new ArrayList<>();
        List<OwnerStatementCalculator.UnpaidBillFact> bills = new ArrayList<>();
        for (int i = 1; i <= 23; i++) {
            payments.add(new OwnerStatementCalculator.OpenPaymentFact(i, LocalDate.of(2027, 1, i), money("10.00"),
                    PaymentDirection.OUT));
        }
        for (int i = 1; i <= 21; i++) {
            bills.add(new OwnerStatementCalculator.UnpaidBillFact(i, LocalDate.of(2027, 2, i), money("5.00")));
        }

        Result result = OwnerStatementCalculator.calculate(new Input(FROM, TO, OWNERS, UNITS, List.of(), List.of(),
                List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), payments,
                bills));

        List<String> codes = result.warnings().stream().map(OwnerStatementCalculator.Warning::code).toList();
        assertThat(codes).filteredOn("OPEN_PAYMENT"::equals).hasSize(20);
        assertThat(codes).filteredOn("UNPAID_BILL"::equals).hasSize(20);
        assertThat(result.warnings()).contains(
                new OwnerStatementCalculator.Warning("OPEN_PAYMENTS_MORE", Map.of("count", "3")),
                new OwnerStatementCalculator.Warning("UNPAID_BILLS_MORE", Map.of("count", "1")));
        assertThat(result.warnings().get(19).params()).containsEntry("date", "2027-01-20")
                .containsEntry("direction", "OUT");
    }

    private static PaymentFact rent(long id, LocalDate date, long leaseId, String reference, long unitId,
            String baseRent, String prepayment) {
        return new PaymentFact(id, date, leaseId, reference, List.of(unitId),
                List.of(new IncomePart("BASE_RENT", money(baseRent)), new IncomePart("PREPAYMENTS", money(prepayment))));
    }

    private static OwnerShare share(Result result, long owner) {
        return result.shares().stream().filter(s -> s.ownerId() == owner).findFirst().orElseThrow();
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }
}
