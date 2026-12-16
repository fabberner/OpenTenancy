package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

/** Deposit calculations with the hand-calculated examples of requirement 072. */
class DepositCalculationTest {

    @Test
    void instalmentsRoundToCentsAndTheLastTakesTheRemainder() {
        assertThat(DepositCalculation.instalments(new BigDecimal("2040.00"), 3)).extracting(BigDecimal::toPlainString)
                .containsExactly("680.00", "680.00", "680.00");
        assertThat(DepositCalculation.instalments(new BigDecimal("1000.00"), 3))
                .extracting(BigDecimal::toPlainString).containsExactly("333.33", "333.33", "333.34");
        assertThat(DepositCalculation.instalments(new BigDecimal("1500.00"), 1))
                .extracting(BigDecimal::toPlainString).containsExactly("1500.00");
    }

    /**
     * Balance 2,040.00 + interest 3.12 = 2,043.12; open rent 450.00 and damage 280.00 are offset (730.00); the
     * retention 300.00 is kept: payout 2,043.12 − 730.00 − 300.00 = 1,013.12.
     */
    @Test
    void settlementOffsetsKeepsAndPaysOut() {
        DepositCalculation.Result result = DepositCalculation.settle(new BigDecimal("2043.12"),
                List.of(new BigDecimal("450.00"), new BigDecimal("280.00")), new BigDecimal("300.00"));

        assertThat(result.offsets()).extracting(BigDecimal::toPlainString).containsExactly("450.00", "280.00");
        assertThat(result.offset()).isEqualByComparingTo("730.00");
        assertThat(result.retention()).isEqualByComparingTo("300.00");
        assertThat(result.payout()).isEqualByComparingTo("1013.12");
        assertThat(result.remainingClaim()).isEqualByComparingTo("0.00");
    }

    /** Deductions of 730.00 on a balance of 500.00: 450.00 and 50.00 are offset, 230.00 stays open, no payout. */
    @Test
    void deductionsAboveTheBalanceStayOpen() {
        DepositCalculation.Result result = DepositCalculation.settle(new BigDecimal("500.00"),
                List.of(new BigDecimal("450.00"), new BigDecimal("280.00")), new BigDecimal("300.00"));

        assertThat(result.offsets()).extracting(BigDecimal::toPlainString).containsExactly("450.00", "50.00");
        assertThat(result.retention()).isEqualByComparingTo("0.00");
        assertThat(result.payout()).isEqualByComparingTo("0.00");
        assertThat(result.remainingClaim()).isEqualByComparingTo("230.00");
    }

    /** Retention 300.00, back payment 186.40: 300.00 − 186.40 = 113.60 is paid out. */
    @Test
    void releasePaysTheBackPaymentAndPaysOutTheRest() {
        DepositCalculation.Release release = DepositCalculation.release(new BigDecimal("300.00"),
                new BigDecimal("186.40"));

        assertThat(release.offset()).isEqualByComparingTo("186.40");
        assertThat(release.payout()).isEqualByComparingTo("113.60");
        // A back payment above the retention: all of it is offset, the rest stays open.
        assertThat(DepositCalculation.release(new BigDecimal("300.00"), new BigDecimal("412.00")).payout())
                .isEqualByComparingTo("0.00");
    }

    private static final BigDecimal DEPOSIT = new BigDecimal("2040.00");

    private static DepositCalculation.Existing existing(int index, String net, String paid) {
        return new DepositCalculation.Existing(index, new BigDecimal(net), new BigDecimal(paid));
    }

    private static Map<Integer, String> plain(Map<Integer, BigDecimal> amounts) {
        Map<Integer, String> result = new TreeMap<>();
        amounts.forEach((index, amount) -> result.put(index, amount.setScale(2).toPlainString()));
        return result;
    }

    /** Requirement 214, case 1: one instalment of 2,040.00 paid in full, changed to 3: nothing changes. */
    @Test
    void fullyPaidInstalmentKeepsItsAmount() {
        assertThat(plain(DepositCalculation.recalculate(DEPOSIT, 3, List.of(existing(0, "2040.00", "2040.00")))))
                .containsExactly(Map.entry(0, "2040.00"), Map.entry(1, "0.00"), Map.entry(2, "0.00"));
    }

    /**
     * Case 2: one instalment of 2,040.00 with 1,500.00 paid, changed to 3. The equal part 680.00 is below the
     * 1,500.00 paid, so the first keeps 1,500.00 (correction −540.00); the remaining 540.00 → 270.00 + 270.00.
     */
    @Test
    void partlyPaidInstalmentKeepsAtLeastItsPayment() {
        assertThat(plain(DepositCalculation.recalculate(DEPOSIT, 3, List.of(existing(0, "2040.00", "1500.00")))))
                .containsExactly(Map.entry(0, "1500.00"), Map.entry(1, "270.00"), Map.entry(2, "270.00"));
    }

    /**
     * Case 3: 3 × 680.00, February paid, March open, changed to 2 in March: February stays 680.00, the remaining
     * 2,040.00 − 680.00 = 1,360.00 goes to March; there is no April instalment.
     */
    @Test
    void fewerInstalmentsLeavePaidOnesAlone() {
        assertThat(plain(DepositCalculation.recalculate(DEPOSIT, 2,
                List.of(existing(0, "680.00", "680.00"), existing(1, "680.00", "0.00")))))
                .containsExactly(Map.entry(0, "680.00"), Map.entry(1, "1360.00"));
    }

    /**
     * 3 × 680.00, February paid, 200.00 paid on March, changed to 1 in March: March is beyond the new number and
     * keeps its 200.00; February is fixed, so it takes the remaining 2,040.00 − 680.00 − 200.00 = 1,160.00 as well
     * (1,840.00).
     */
    @Test
    void partlyPaidInstalmentBeyondTheNewNumberKeepsItsPayment() {
        assertThat(plain(DepositCalculation.recalculate(DEPOSIT, 1,
                List.of(existing(0, "680.00", "680.00"), existing(1, "680.00", "200.00")))))
                .containsExactly(Map.entry(0, "1840.00"), Map.entry(1, "200.00"));
    }

    /** Nothing paid: the plain instalments; unpaid instalments beyond the new number get 0.00. */
    @Test
    void withoutPaymentsThePlainInstalments() {
        assertThat(plain(DepositCalculation.recalculate(new BigDecimal("1000.00"), 3,
                List.of(existing(0, "1000.00", "0.00")))))
                .containsExactly(Map.entry(0, "333.33"), Map.entry(1, "333.33"), Map.entry(2, "333.34"));
        assertThat(plain(DepositCalculation.recalculate(DEPOSIT, 1,
                List.of(existing(0, "680.00", "0.00"), existing(1, "680.00", "0.00"), existing(2, "680.00", "0.00")))))
                .containsExactly(Map.entry(0, "2040.00"), Map.entry(1, "0.00"), Map.entry(2, "0.00"));
    }

    /**
     * 2 × 680.00 paid: lowered to 1,500.00, the third instalment becomes 1,500.00 − 1,360.00 = 140.00; lowered to
     * 1,000.00 (below the 1,360.00 paid, decision 608), the last paid one is lowered by 360.00 to 320.00 (credit).
     */
    @Test
    void loweredBelowWhatWasPaidLowersTheLastPaidInstalment() {
        assertThat(plain(DepositCalculation.recalculate(new BigDecimal("1500.00"), 3,
                List.of(existing(0, "680.00", "680.00"), existing(1, "680.00", "680.00"), existing(2, "680.00", "0.00")))))
                .containsExactly(Map.entry(0, "680.00"), Map.entry(1, "680.00"), Map.entry(2, "140.00"));
        assertThat(plain(DepositCalculation.recalculate(new BigDecimal("1000.00"), 3,
                List.of(existing(0, "680.00", "680.00"), existing(1, "680.00", "680.00")))))
                .containsExactly(Map.entry(0, "680.00"), Map.entry(1, "320.00"), Map.entry(2, "0.00"));
    }
}
