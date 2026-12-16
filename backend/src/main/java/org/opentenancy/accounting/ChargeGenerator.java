package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.tenancy.LeaseBilling;
import org.opentenancy.tenancy.RentComponent;
import org.opentenancy.tenancy.RentComponentType;

/**
 * Computes the charges a lease should have up to a month (requirement 007); pure calculation without database
 * access.
 *
 * <ul>
 *   <li>One RENT charge per rent component type and month the lease covers, from the start month on.</li>
 *   <li>Partial months (start, end, rent change): monthly amount × days covered ÷ calendar days of the month,
 *       rounded HALF_UP to cents per rent term, then added up (decision 24).</li>
 *   <li>Due on the lease's own due date, otherwise on the third working day of the month in Germany and on the
 *       first day elsewhere ({@link RentDueDates}), in the first month not before the start (decisions 23, 198,
 *       220).</li>
 *   <li>The deposit is due on the start date (decision 22); in instalments, the second and third with the
 *       second and third monthly rent (requirement 072).</li>
 *   <li>Nothing is generated for months before the accounting start of the organization.</li>
 * </ul>
 */
final class ChargeGenerator {

    /** Rent lines that are prepayments on utility costs (settled by the utility statement). */
    private static final Set<RentComponentType> PREPAYMENTS = EnumSet.of(RentComponentType.UTILITY_PREPAYMENT,
            RentComponentType.HEATING_PREPAYMENT);

    private ChargeGenerator() {
    }

    /**
     * @param accountingStart first month with charges; empty for the start of the lease
     * @param lastMonth       last month to charge, usually the current month
     */
    static List<TargetCharge> targets(LeaseBilling lease, YearMonth accountingStart, YearMonth lastMonth) {
        List<TargetCharge> targets = new ArrayList<>();
        YearMonth first = YearMonth.from(lease.startDate());
        if (accountingStart != null && accountingStart.isAfter(first)) {
            first = accountingStart;
        }
        YearMonth last = lease.endDate() == null || YearMonth.from(lease.endDate()).isAfter(lastMonth) ? lastMonth
                : YearMonth.from(lease.endDate());
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            targets.addAll(rentOf(lease, month));
        }
        YearMonth startMonth = YearMonth.from(lease.startDate());
        if (lease.depositAmount() != null && (accountingStart == null || !startMonth.isBefore(accountingStart))) {
            targets.addAll(depositOf(lease, lastMonth));
        }
        return targets;
    }

    /**
     * The deposit in 1-3 instalments (requirement 072): the first due on the start date, the others with the
     * second and third monthly rent; each in the month it is due, so later instalments appear month by month.
     */
    private static List<TargetCharge> depositOf(LeaseBilling lease, YearMonth lastMonth) {
        List<TargetCharge> targets = new ArrayList<>();
        List<BigDecimal> parts = DepositCalculation.instalments(lease.depositAmount(),
                Math.clamp(lease.depositInstalments(), 1, 3));
        YearMonth startMonth = YearMonth.from(lease.startDate());
        for (int i = 0; i < parts.size(); i++) {
            YearMonth month = startMonth.plusMonths(i);
            if (month.isAfter(lastMonth)) {
                break;
            }
            LocalDate day = i == 0 ? lease.startDate() : month.atDay(1);
            LocalDate due = i == 0 ? lease.startDate() : RentDueDates.dueDate(lease, month);
            targets.add(new TargetCharge(ChargeType.DEPOSIT, null, day, day, parts.get(i), due,
                    parts.size() == 1 ? null : (i + 1) + "/" + parts.size()));
        }
        return targets;
    }

    /**
     * The utility and heating prepayments the lease agrees for the months whose charge period starts between
     * {@code from} and {@code to} (both inclusive), computed like the charges themselves (partial months by days).
     * Months and lines in {@code charged} already have a charge and are left out. The utility statement uses this
     * for the months before the accounting start, which normally have no charges (decision 127).
     */
    static BigDecimal agreedPrepayments(LeaseBilling lease, LocalDate from, LocalDate to,
            Set<TargetCharge.Key> charged) {
        if (to.isBefore(from)) {
            return BigDecimal.ZERO;
        }
        return targets(lease, YearMonth.from(from), YearMonth.from(to)).stream()
                .filter(t -> t.type() == ChargeType.RENT && PREPAYMENTS.contains(t.rentComponentType()))
                .filter(t -> !t.periodFrom().isBefore(from) && !t.periodFrom().isAfter(to))
                .filter(t -> !charged.contains(t.key()))
                .map(TargetCharge::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<TargetCharge> rentOf(LeaseBilling lease, YearMonth month) {
        LocalDate from = max(month.atDay(1), lease.startDate());
        LocalDate to = lease.endDate() == null ? month.atEndOfMonth() : min(month.atEndOfMonth(), lease.endDate());
        int daysInMonth = month.lengthOfMonth();
        Map<RentComponentType, BigDecimal> amounts = new LinkedHashMap<>();
        Map<RentComponentType, List<String>> descriptions = new LinkedHashMap<>();
        for (LeaseBilling.Term term : lease.terms()) {
            LocalDate segmentFrom = max(from, term.validFrom());
            LocalDate segmentTo = term.validTo() == null ? to : min(to, term.validTo());
            if (segmentFrom.isAfter(segmentTo)) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(segmentFrom, segmentTo) + 1;
            for (RentComponent component : term.components()) {
                amounts.merge(component.type(), share(component.amount(), days, daysInMonth), BigDecimal::add);
                if (component.description() != null) {
                    descriptions.computeIfAbsent(component.type(), k -> new ArrayList<>())
                            .add(component.description());
                }
            }
        }
        LocalDate due = max(RentDueDates.dueDate(lease, month), from);
        return amounts.entrySet().stream()
                .filter(e -> e.getValue().signum() > 0)
                .map(e -> new TargetCharge(ChargeType.RENT, e.getKey(), from, to, e.getValue(), due,
                        descriptions.containsKey(e.getKey())
                                ? descriptions.get(e.getKey()).stream().distinct().collect(Collectors.joining(", "))
                                : null))
                .toList();
    }

    /** Monthly amount for the covered days; whole months keep the exact amount. */
    static BigDecimal share(BigDecimal monthly, long days, int daysInMonth) {
        if (days == daysInMonth) {
            return monthly;
        }
        return monthly.multiply(BigDecimal.valueOf(days)).divide(BigDecimal.valueOf(daysInMonth), 2,
                RoundingMode.HALF_UP);
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
