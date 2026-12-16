package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.Allocator.Allocation;
import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.PaymentMatcher.LeaseCandidate;
import org.opentenancy.accounting.PaymentMatcher.Reason;
import org.opentenancy.tenancy.RentComponentType;
import org.junit.jupiter.api.Test;

/** Order of allocation (decision 28) and lease matching (decision 29) with hand-calculated examples. */
class AllocationRulesTest {

    private static final LocalDate FEBRUARY = LocalDate.of(2027, 2, 3);
    private static final LocalDate MARCH = LocalDate.of(2027, 3, 3);

    @Test
    void partialPaymentGoesToTheOldestMonthBaseRentFirst() {
        // Open: February 750.00 + 200.00, March 750.00 + 200.00. Paid 1,200.00:
        // February base rent 750.00, February prepayment 200.00, March base rent 250.00.
        List<OpenCharge> open = List.of(
                rent(4, MARCH, RentComponentType.UTILITY_PREPAYMENT, "200.00"),
                rent(3, MARCH, RentComponentType.BASE_RENT, "750.00"),
                rent(2, FEBRUARY, RentComponentType.UTILITY_PREPAYMENT, "200.00"),
                rent(1, FEBRUARY, RentComponentType.BASE_RENT, "750.00"));

        assertThat(Allocator.allocate(new BigDecimal("1200.00"), open)).containsExactly(
                allocation(1, "750.00"), allocation(2, "200.00"), allocation(3, "250.00"));
    }

    @Test
    void feesComeFirst() {
        // With a fee of 2.50: 2.50 fee, 750.00 and 200.00 for February, 247.50 for March base rent.
        List<OpenCharge> open = List.of(
                rent(1, FEBRUARY, RentComponentType.BASE_RENT, "750.00"),
                rent(2, FEBRUARY, RentComponentType.UTILITY_PREPAYMENT, "200.00"),
                rent(3, MARCH, RentComponentType.BASE_RENT, "750.00"),
                new OpenCharge(9, ChargeType.DUNNING_FEE, null, LocalDate.of(2027, 3, 20), new BigDecimal("2.50")));

        assertThat(Allocator.allocate(new BigDecimal("1200.00"), open)).containsExactly(
                allocation(9, "2.50"), allocation(1, "750.00"), allocation(2, "200.00"), allocation(3, "247.50"));
    }

    @Test
    void overpaymentLeavesCreditAndPartlyPaidChargesKeepTheirRest() {
        List<OpenCharge> open = List.of(rent(1, FEBRUARY, RentComponentType.BASE_RENT, "100.00"),
                new OpenCharge(2, ChargeType.DEPOSIT, null, FEBRUARY, new BigDecimal("50.00")));

        List<Allocation> allocations = Allocator.allocate(new BigDecimal("400.00"), open);

        assertThat(allocations).containsExactly(allocation(1, "100.00"), allocation(2, "50.00"));
        assertThat(allocations.stream().map(Allocation::amount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("150.00");
    }

    @Test
    void matchesByReferenceThenIbanThenNameAndAmount() {
        LeaseCandidate schulz = lease(1, "M-000001", "Schulz, Jonas", "DE89370400440532013000", "1155.00",
                "1155.00");
        LeaseCandidate neumann = lease(2, "M-000002", "Neumann, Lena", "DE44500105175407324931", "0.00", "840.00");
        List<LeaseCandidate> leases = List.of(schulz, neumann);

        PaymentMatcher.Result byReference = PaymentMatcher.match("Miete M 000002", "Somebody", null,
                new BigDecimal("840.00"), leases);
        assertThat(byReference.leaseId()).isEqualTo(2);
        assertThat(byReference.suggestions().getFirst().reason()).isEqualTo(Reason.REFERENCE);
        assertThat(byReference.automatic()).isTrue();

        PaymentMatcher.Result byIban = PaymentMatcher.match("Miete", "J. Schulz", "DE89 3704 0044 0532 0130 00",
                new BigDecimal("1155.00"), leases);
        assertThat(byIban.leaseId()).isEqualTo(1);
        assertThat(byIban.automatic()).isTrue();

        PaymentMatcher.Result byName = PaymentMatcher.match(null, "NEUMANN LENA", null, new BigDecimal("840.00"),
                leases);
        assertThat(byName.leaseId()).isEqualTo(2);
        assertThat(byName.suggestions().getFirst().reason()).isEqualTo(Reason.NAME_AND_AMOUNT);
    }

    @Test
    void ambiguousOrNonMatchingAmountsAreOnlySuggested() {
        LeaseCandidate first = lease(1, "M-000001", "Schulz, Jonas", "DE89370400440532013000", "500.00", "1155.00");
        LeaseCandidate second = lease(3, "M-000003", "Schulz, Jonas", "DE89370400440532013000", "0.00", "60.00");

        PaymentMatcher.Result twoLeases = PaymentMatcher.match(null, null, "DE89370400440532013000",
                new BigDecimal("1155.00"), List.of(first, second));
        assertThat(twoLeases.suggestions()).hasSize(2);
        assertThat(twoLeases.leaseId()).isNull();
        assertThat(twoLeases.automatic()).isFalse();

        PaymentMatcher.Result partial = PaymentMatcher.match(null, null, "DE89370400440532013000",
                new BigDecimal("300.00"), List.of(first));
        assertThat(partial.leaseId()).isEqualTo(1);
        assertThat(partial.automatic()).isFalse();

        assertThat(PaymentMatcher.match("Gutschrift", "Unbekannt", null, new BigDecimal("10.00"),
                List.of(first)).suggestions()).isEmpty();
    }

    private static OpenCharge rent(long id, LocalDate due, RentComponentType type, String open) {
        return new OpenCharge(id, ChargeType.RENT, type, due, new BigDecimal(open));
    }

    private static Allocation allocation(long chargeId, String amount) {
        return new Allocation(chargeId, new BigDecimal(amount));
    }

    private static LeaseCandidate lease(long id, String reference, String name, String iban, String open,
            String rent) {
        return new LeaseCandidate(id, reference, List.of(name), List.of(iban), new BigDecimal(open),
                new BigDecimal(rent));
    }
}
