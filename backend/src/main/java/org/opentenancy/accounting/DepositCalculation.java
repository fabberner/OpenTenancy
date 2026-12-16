package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Deposit calculations (requirement 072, decision 241); pure functions.
 *
 * <ul>
 *   <li>Instalments: the amount split into 1-3 parts rounded to cents, the last one takes the remainder.</li>
 *   <li>Settlement: the deductions are offset from the balance first (in their order, an open item at most up to
 *       what is open), then the retention is kept from what remains, the rest is paid out. Deductions above the
 *       balance stay open on the lease account.</li>
 *   <li>Release: the retention pays the back payments of the utility statement, the rest is paid out.</li>
 *   <li>Recalculation after a change (requirement 214, L40): each instalment keeps at least what was paid on it;
 *       see {@link #recalculate}.</li>
 * </ul>
 */
final class DepositCalculation {

    private DepositCalculation() {
    }

    /** The instalments of a deposit: 2,040.00 in 3 → 680.00 × 3; 1,000.00 in 3 → 333.33, 333.33, 333.34. */
    static List<BigDecimal> instalments(BigDecimal amount, int count) {
        if (count < 1 || count > 3) {
            throw new IllegalArgumentException("1-3 instalments");
        }
        BigDecimal part = amount.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        List<BigDecimal> parts = new ArrayList<>();
        for (int i = 0; i < count - 1; i++) {
            parts.add(part);
        }
        parts.add(amount.subtract(part.multiply(BigDecimal.valueOf(count - 1L))));
        return parts;
    }

    /**
     * An instalment that is already charged: its index from the start month (0 = the first), its net amount
     * (charge plus corrections) and what was paid on it.
     */
    record Existing(int index, BigDecimal net, BigDecimal paid) {
    }

    /**
     * The amounts of the instalments after a change of the deposit amount or the number of instalments (requirement
     * 214, L40), by index from the start month. Leases without payments on the deposit get exactly
     * {@link #instalments}.
     *
     * <ul>
     *   <li>Fixed: a fully paid instalment keeps its amount; a partly paid one beyond the new number keeps its paid
     *       amount.</li>
     *   <li>The remaining amount (deposit − fixed) is split over the other instalments among the first
     *       {@code count} as {@link #instalments} does; a partly paid one never gets less than its paid amount, the
     *       rest is then split over the following ones.</li>
     *   <li>Instalments beyond {@code count} that nothing was paid on get 0.00.</li>
     *   <li>No other instalment left to take a remaining amount: the last of the first {@code count} takes it.</li>
     *   <li>Deposit lowered below what was paid (decision 608): every instalment keeps its paid amount, the last
     *       paid ones are lowered by the difference, which becomes credit on the lease account.</li>
     * </ul>
     */
    static Map<Integer, BigDecimal> recalculate(BigDecimal amount, int count, List<Existing> existing) {
        int number = Math.clamp(count, 1, 3);
        Map<Integer, BigDecimal> paid = new TreeMap<>();
        Map<Integer, BigDecimal> net = new TreeMap<>();
        for (Existing instalment : existing) {
            net.merge(instalment.index(), instalment.net(), BigDecimal::add);
            paid.merge(instalment.index(), instalment.paid(), BigDecimal::add);
        }
        // What counts as paid on an instalment: never more than its net amount.
        paid.replaceAll((index, value) -> value.min(net.get(index).max(BigDecimal.ZERO)).max(BigDecimal.ZERO));
        int last = Math.max(number - 1, net.keySet().stream().mapToInt(Integer::intValue).max().orElse(0));
        Map<Integer, BigDecimal> result = new TreeMap<>();
        for (int index = 0; index <= last; index++) {
            result.put(index, BigDecimal.ZERO);
        }
        BigDecimal totalPaid = paid.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.compareTo(totalPaid) < 0) {
            return lowered(result, paid, totalPaid.subtract(amount));
        }
        BigDecimal remaining = amount;
        List<Integer> open = new ArrayList<>();
        for (int index = 0; index <= last; index++) {
            BigDecimal paidOn = paid.getOrDefault(index, BigDecimal.ZERO);
            boolean fullyPaid = paidOn.signum() > 0 && paidOn.compareTo(net.get(index)) >= 0;
            if (fullyPaid || index >= number && paidOn.signum() > 0) {
                result.put(index, paidOn);
                remaining = remaining.subtract(paidOn);
            } else if (index < number) {
                open.add(index);
            }
        }
        if (open.isEmpty()) {
            result.merge(number - 1, remaining, BigDecimal::add);
            return result;
        }
        split(result, open, paid, remaining);
        return result;
    }

    /** Splits the remaining amount over the open instalments; a partly paid one gets at least its paid amount. */
    private static void split(Map<Integer, BigDecimal> result, List<Integer> open, Map<Integer, BigDecimal> paid,
            BigDecimal remaining) {
        List<Integer> left = new ArrayList<>(open);
        BigDecimal rest = remaining;
        while (!left.isEmpty()) {
            List<BigDecimal> parts = instalments(rest, left.size());
            int raised = -1;
            for (int i = 0; i < left.size(); i++) {
                if (paid.getOrDefault(left.get(i), BigDecimal.ZERO).compareTo(parts.get(i)) > 0) {
                    raised = i;
                    break;
                }
            }
            if (raised < 0) {
                for (int i = 0; i < left.size(); i++) {
                    result.put(left.get(i), parts.get(i));
                }
                return;
            }
            // The first instalment whose part is below its payment keeps the payment; the others share the rest.
            int index = left.remove(raised);
            BigDecimal paidOn = paid.get(index);
            result.put(index, paidOn);
            rest = rest.subtract(paidOn);
        }
    }

    private static Map<Integer, BigDecimal> lowered(Map<Integer, BigDecimal> result, Map<Integer, BigDecimal> paid,
            BigDecimal excess) {
        paid.forEach(result::put);
        BigDecimal left = excess;
        for (int index = result.size() - 1; index >= 0 && left.signum() > 0; index--) {
            BigDecimal value = result.get(index);
            BigDecimal cut = value.min(left);
            result.put(index, value.subtract(cut));
            left = left.subtract(cut);
        }
        return result;
    }

    /** What a settlement offsets, keeps and pays out. */
    record Result(BigDecimal balance, BigDecimal deductions, List<BigDecimal> offsets, BigDecimal offset,
            BigDecimal retention, BigDecimal payout, BigDecimal remainingClaim) {
    }

    /**
     * @param balance    deposit received plus interest minus earlier offsets
     * @param deductions the amounts of the deductions, in their order
     * @param retention  the amount to keep for the pending utility statement
     */
    static Result settle(BigDecimal balance, List<BigDecimal> deductions, BigDecimal retention) {
        BigDecimal available = balance.max(BigDecimal.ZERO);
        List<BigDecimal> offsets = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal offset = BigDecimal.ZERO;
        for (BigDecimal deduction : deductions) {
            BigDecimal part = deduction.min(available.subtract(offset));
            offsets.add(part);
            offset = offset.add(part);
            total = total.add(deduction);
        }
        BigDecimal kept = retention.min(available.subtract(offset));
        BigDecimal payout = available.subtract(offset).subtract(kept);
        return new Result(balance, total, List.copyOf(offsets), offset, kept, payout, total.subtract(offset));
    }

    /** Release of a retention: what pays the open back payments and what is paid out. */
    record Release(BigDecimal offset, BigDecimal payout) {
    }

    static Release release(BigDecimal retention, BigDecimal openBackPayments) {
        BigDecimal offset = retention.min(openBackPayments.max(BigDecimal.ZERO));
        return new Release(offset, retention.subtract(offset));
    }
}
