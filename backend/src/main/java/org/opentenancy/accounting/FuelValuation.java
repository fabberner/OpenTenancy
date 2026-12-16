package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Costs of the fuel consumed in a period for oil and pellets (§ 7 (2) HeizkostenV, decision 98): opening stock plus
 * purchases minus closing stock, valued first-in-first-out. The opening stock consists of the latest purchases before
 * the period; if those do not cover it, the rest is valued at the earliest known price. CO₂ emissions and CO₂ costs
 * of the purchases follow the quantity the same way. Pure.
 */
final class FuelValuation {

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    private FuelValuation() {
    }

    /** A fuel bill: quantity (litres or kilograms), apportionable amount and the CO₂ figures stated on it. */
    record Purchase(LocalDate date, BigDecimal quantity, BigDecimal amount, BigDecimal co2Kg, BigDecimal co2Costs) {
    }

    /** What was consumed in the period; {@code incomplete}: the purchases before the period did not cover the stock. */
    record Consumed(BigDecimal quantity, BigDecimal amount, BigDecimal co2Kg, BigDecimal co2Costs,
            boolean incomplete) {
    }

    private record Lot(BigDecimal quantity, BigDecimal pricePerUnit, BigDecimal co2KgPerUnit,
            BigDecimal co2CostsPerUnit) {

        static Lot of(Purchase p, BigDecimal quantity) {
            return new Lot(quantity, p.amount().divide(p.quantity(), PRECISION),
                    zeroIfNull(p.co2Kg()).divide(p.quantity(), PRECISION),
                    zeroIfNull(p.co2Costs()).divide(p.quantity(), PRECISION));
        }
    }

    static Consumed consumed(List<Purchase> purchases, BigDecimal openingStock, BigDecimal closingStock,
            LocalDate from, LocalDate to) {
        List<Purchase> sorted = purchases.stream().sorted(Comparator.comparing(Purchase::date)).toList();
        List<Purchase> before = sorted.stream().filter(p -> p.date().isBefore(from)).toList();
        List<Purchase> during = sorted.stream().filter(p -> !p.date().isBefore(from) && !p.date().isAfter(to))
                .toList();

        // The opening stock: the newest purchases before the period, oldest of them first.
        Deque<Lot> queue = new ArrayDeque<>();
        BigDecimal open = openingStock;
        List<Lot> opening = new ArrayList<>();
        for (int i = before.size() - 1; i >= 0 && open.signum() > 0; i--) {
            BigDecimal take = before.get(i).quantity().min(open);
            opening.addFirst(Lot.of(before.get(i), take));
            open = open.subtract(take);
        }
        boolean incomplete = open.signum() > 0;
        if (incomplete) {
            Purchase earliest = !before.isEmpty() ? before.getFirst() : !during.isEmpty() ? during.getFirst() : null;
            opening.addFirst(earliest == null ? new Lot(open, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                    : Lot.of(earliest, open));
        }
        queue.addAll(opening);
        during.forEach(p -> queue.addLast(Lot.of(p, p.quantity())));

        BigDecimal purchased = during.stream().map(Purchase::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal quantity = openingStock.add(purchased).subtract(closingStock).max(BigDecimal.ZERO);
        BigDecimal rest = quantity;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal co2Kg = BigDecimal.ZERO;
        BigDecimal co2Costs = BigDecimal.ZERO;
        while (rest.signum() > 0 && !queue.isEmpty()) {
            Lot lot = queue.removeFirst();
            BigDecimal take = lot.quantity().min(rest);
            amount = amount.add(take.multiply(lot.pricePerUnit(), PRECISION));
            co2Kg = co2Kg.add(take.multiply(lot.co2KgPerUnit(), PRECISION));
            co2Costs = co2Costs.add(take.multiply(lot.co2CostsPerUnit(), PRECISION));
            rest = rest.subtract(take);
        }
        return new Consumed(quantity, amount, co2Kg, co2Costs, incomplete);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
