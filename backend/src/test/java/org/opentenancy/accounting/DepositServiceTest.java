package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.DepositRepository.DepositInfo;
import org.opentenancy.accounting.DepositRepository.Settlement;
import org.opentenancy.accounting.DepositService.Status;
import org.junit.jupiter.api.Test;

/** Status, received amount and held balance of deposits (requirement 072). */
class DepositServiceTest {

    private static final BigDecimal AMOUNT = new BigDecimal("2040.00");

    @Test
    void statusFollowsTheMoneyAndTheSettlement() {
        DepositInfo cash = deposit("CASH", null);
        assertThat(DepositService.status(cash, BigDecimal.ZERO, null)).isEqualTo(Status.AGREED);
        assertThat(DepositService.status(cash, new BigDecimal("680.00"), null)).isEqualTo(Status.PARTLY_RECEIVED);
        assertThat(DepositService.status(cash, AMOUNT, null)).isEqualTo(Status.RECEIVED);
        assertThat(DepositService.status(cash, AMOUNT, settlement("DRAFT", "0", "0")))
                .isEqualTo(Status.SETTLEMENT_IN_PROGRESS);
        assertThat(DepositService.status(cash, AMOUNT, settlement("FINAL", "300.00", "1013.12")))
                .isEqualTo(Status.SETTLEMENT_IN_PROGRESS);
        assertThat(DepositService.status(cash, AMOUNT, settlement("FINAL", "0", "1013.12"))).isEqualTo(Status.REPAID);
        assertThat(DepositService.status(cash, AMOUNT, settlement("FINAL", "0", "0"))).isEqualTo(Status.KEPT);
        // Guarantees: received by date, repaid when the document is returned.
        assertThat(DepositService.status(deposit("BANK_GUARANTEE", LocalDate.of(2025, 1, 1)), BigDecimal.ZERO, null))
                .isEqualTo(Status.RECEIVED);
    }

    @Test
    void receivedWithoutChargesCountsByTheDateOfReceipt() {
        assertThat(DepositService.received(deposit("CASH", LocalDate.of(2017, 3, 20)), null)).isEqualTo(AMOUNT);
        assertThat(DepositService.received(deposit("CASH", null), null)).isZero();
        assertThat(DepositService.received(deposit("CASH", null),
                new DepositRepository.ChargedDeposit(AMOUNT, new BigDecimal("1360.00")))).isEqualTo("1360.00");
        assertThat(DepositService.received(deposit("SURETY", LocalDate.of(2025, 1, 1)), null)).isZero();
    }

    @Test
    void theOverviewShowsWhatIsStillHeld() {
        BigDecimal balance = new BigDecimal("2043.12");
        assertThat(DepositService.held(Status.RECEIVED, null, balance)).isEqualTo(balance);
        assertThat(DepositService.held(Status.SETTLEMENT_IN_PROGRESS, settlement("FINAL", "300.00", "1013.12"),
                balance)).isEqualTo("300.00");
        assertThat(DepositService.held(Status.REPAID, settlement("RETENTION_RELEASED", "300.00", "1013.12"),
                balance)).isZero();
    }

    private static DepositInfo deposit(String type, LocalDate received) {
        return new DepositInfo(1, 2, "M-000002", 3, "Lindenhof", "DE", type, AMOUNT, 1, received, null, null,
                LocalDate.of(2026, 10, 31), null);
    }

    private static Settlement settlement(String status, String retention, String payout) {
        return new Settlement(1, 1, status, AMOUNT, BigDecimal.ZERO, new BigDecimal(retention), null,
                new BigDecimal(payout), null, null, null, null, null, null, null, null, null, List.of(), 0);
    }
}
