package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Proposals for dunning notices and the hint on arrears relevant for termination (requirement 009). Pure logic.
 */
final class DunningRules {

    static final int MAX_LEVEL = 3;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private DunningRules() {
    }

    /** An overdue charge: due before today and not fully paid. */
    record Overdue(long chargeId, ChargeType type, LocalDate dueDate, LocalDate periodFrom, BigDecimal open) {
    }

    /** Thresholds of the organization (decision 30). */
    record Policy(BigDecimal minimumAmount, int graceDays) {
    }

    /**
     * The last approved, not cancelled notice of the lease: its level, payment deadline and whether all charges it
     * listed are paid meanwhile (then dunning starts again at level 1).
     */
    record LastNotice(int level, LocalDate deadline, boolean settled) {
    }

    /**
     * The level of the next notice, or 0 for no proposal: the overdue amount reaches the minimum, the oldest overdue
     * charge is older than the grace days, and the deadline of the last notice has expired. After the final level no
     * further notice is proposed.
     */
    static int proposedLevel(List<Overdue> overdue, Policy policy, LastNotice last, LocalDate today) {
        BigDecimal total = overdue.stream().map(Overdue::open).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (overdue.isEmpty() || total.compareTo(policy.minimumAmount()) < 0 || total.signum() <= 0) {
            return 0;
        }
        LocalDate oldest = overdue.stream().map(Overdue::dueDate).min(LocalDate::compareTo).orElseThrow();
        if (!oldest.plusDays(policy.graceDays()).isBefore(today)) {
            return 0;
        }
        if (last == null || last.settled()) {
            return 1;
        }
        if (last.level() >= MAX_LEVEL || !last.deadline().isBefore(today)) {
            return 0;
        }
        return last.level() + 1;
    }

    /**
     * § 543 (2) sentence 1 no. 3 BGB (with § 569 (3) no. 1 for residential leases): the tenant is in arrears with
     * the rent of two consecutive months by more than one monthly rent, or over more than two due dates by an amount
     * that reaches two monthly rents. Only RENT charges count. A hint, not a legal assessment.
     */
    static boolean relevantForTermination(List<Overdue> overdue, BigDecimal monthlyRent) {
        if (monthlyRent == null || monthlyRent.signum() <= 0) {
            return false;
        }
        Map<YearMonth, BigDecimal> byMonth = new TreeMap<>();
        for (Overdue o : overdue) {
            if (o.type() == ChargeType.RENT && o.open().signum() > 0) {
                byMonth.merge(YearMonth.from(o.periodFrom()), o.open(), BigDecimal::add);
            }
        }
        BigDecimal total = byMonth.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (byMonth.size() > 2 && total.compareTo(monthlyRent.multiply(TWO)) >= 0) {
            return true;
        }
        for (Map.Entry<YearMonth, BigDecimal> month : byMonth.entrySet()) {
            BigDecimal next = byMonth.get(month.getKey().plusMonths(1));
            if (next != null && month.getValue().add(next).compareTo(monthlyRent) > 0) {
                return true;
            }
        }
        return false;
    }
}
