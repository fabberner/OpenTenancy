package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.FuelValuation.Consumed;
import org.opentenancy.accounting.FuelValuation.Purchase;
import org.junit.jupiter.api.Test;

/** First-in-first-out valuation of oil and pellets (decision 98), hand-calculated. */
class FuelValuationTest {

    private static final LocalDate FROM = LocalDate.of(2025, 1, 1);
    private static final LocalDate TO = LocalDate.of(2025, 12, 31);

    @Test
    void openingStockIsTheLatestPurchaseAndIsConsumedFirst() {
        // Opening stock 2,000 l from the October 2024 purchase (1.00 €/l); purchases 2025: 2,000 l at 1.20 €/l,
        // 2,500 l at 1.10 €/l; closing stock 1,500 l. Consumed 2,000 + 4,500 − 1,500 = 5,000 l:
        // 2,000 × 1.00 + 2,000 × 1.20 + 1,000 × 1.10 = 5,500.00 €. CO₂ 2.66 kg/l → 13,300 kg; CO₂ costs
        // 0.15 €/l → 750.00 €.
        List<Purchase> purchases = List.of(
                purchase("2024-10-01", 3000, "3000.00"),
                purchase("2025-03-01", 2000, "2400.00"),
                purchase("2025-10-01", 2500, "2750.00"));

        Consumed consumed = FuelValuation.consumed(purchases, BigDecimal.valueOf(2000), BigDecimal.valueOf(1500),
                FROM, TO);

        assertThat(consumed.quantity()).isEqualByComparingTo("5000");
        assertThat(consumed.amount()).isEqualByComparingTo("5500.00");
        assertThat(consumed.co2Kg()).isEqualByComparingTo("13300");
        assertThat(consumed.co2Costs()).isEqualByComparingTo("750.00");
        assertThat(consumed.incomplete()).isFalse();
    }

    @Test
    void openingStockFromSeveralEarlierPurchases() {
        // Opening stock 1,500 l: 1,000 l of the September purchase (0.90 €/l, the newest) and 500 l of the
        // June purchase (0.80 €/l). Nothing bought in 2025, closing stock 300 l: 1,200 l consumed, the June
        // rest first: 500 × 0.80 + 700 × 0.90 = 1,030.00 €.
        List<Purchase> purchases = List.of(
                purchase("2024-06-01", 2000, "1600.00"),
                purchase("2024-09-01", 1000, "900.00"));

        Consumed consumed = FuelValuation.consumed(purchases, BigDecimal.valueOf(1500), BigDecimal.valueOf(300),
                FROM, TO);

        assertThat(consumed.amount()).isEqualByComparingTo("1030.00");
    }

    @Test
    void stockWithoutKnownPurchasesIsValuedAtTheEarliestKnownPrice() {
        // 1,000 l opening stock without earlier bill: valued like the first purchase of the year (1.20 €/l).
        // Consumed 1,000 + 2,000 − 0 = 3,000 l = 3,600.00 €.
        Consumed consumed = FuelValuation.consumed(List.of(purchase("2025-03-01", 2000, "2400.00")),
                BigDecimal.valueOf(1000), BigDecimal.ZERO, FROM, TO);

        assertThat(consumed.amount()).isEqualByComparingTo("3600.00");
        assertThat(consumed.incomplete()).isTrue();
    }

    private static Purchase purchase(String date, int litres, String amount) {
        BigDecimal quantity = BigDecimal.valueOf(litres);
        return new Purchase(LocalDate.parse(date), quantity, new BigDecimal(amount),
                quantity.multiply(new BigDecimal("2.66")), quantity.multiply(new BigDecimal("0.15")));
    }
}
