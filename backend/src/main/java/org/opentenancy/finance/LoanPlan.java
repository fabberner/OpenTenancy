package org.opentenancy.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The repayment plan of a loan (requirement 070, decision 235); a pure calculation.
 *
 * <ul>
 *   <li>Instalments are due monthly on the day of the first instalment. Interest of a period is the debt at its
 *       start × rate ÷ 12 (30/360), rounded half up to cents; a first period that is not one month long is
 *       calculated by its days ÷ 360.</li>
 *   <li>Annuity: the repayment is the instalment minus the interest. Repayment loan: the fixed repayment plus the
 *       interest. Bullet loan: interest only, the debt on the end date.</li>
 *   <li>Events apply from their date: a special repayment and a debt correction before the period that starts on or
 *       after it, a new rate (and instalment) for the periods starting on or after it.</li>
 *   <li>The plan ends when the debt is repaid, on the end date, or after 50 years.</li>
 * </ul>
 */
public final class LoanPlan {

    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal DAYS = BigDecimal.valueOf(360);
    private static final int MAX_MONTHS = 600;

    private LoanPlan() {
    }

    public enum Type {
        ANNUITY,
        REPAYMENT,
        BULLET
    }

    public enum EventType {
        SPECIAL_REPAYMENT,
        RATE_CHANGE,
        DEBT_CORRECTION
    }

    /** The terms of a loan; {@code instalment} for annuities, {@code repayment} for repayment loans. */
    public record Terms(Type type, BigDecimal principal, LocalDate payoutDate, BigDecimal interestRate,
            BigDecimal instalment, BigDecimal repayment, LocalDate firstInstalmentDate, LocalDate endDate) {
    }

    /** A change of a loan; the fields used depend on the type. */
    public record Event(LocalDate date, EventType type, BigDecimal amount, BigDecimal interestRate,
            BigDecimal instalment) {
    }

    /** One instalment: the period it pays interest for, interest, repayment, special repayments, debt after. */
    public record Line(LocalDate dueDate, LocalDate periodFrom, BigDecimal interestRate, BigDecimal interest,
            BigDecimal repayment, BigDecimal specialRepayment, BigDecimal payment, BigDecimal remainingDebt) {
    }

    /** Sums of a calendar year; {@code debtAtYearEnd} after the last instalment of the year. */
    public record Year(int year, BigDecimal interest, BigDecimal repayment, BigDecimal debtAtYearEnd) {
    }

    public static List<Line> plan(Terms terms, List<Event> events) {
        List<Event> pending = new ArrayList<>(events);
        pending.sort(Comparator.comparing(Event::date));
        List<Line> lines = new ArrayList<>();
        BigDecimal debt = terms.principal();
        BigDecimal rate = terms.interestRate();
        BigDecimal instalment = terms.instalment();
        LocalDate periodFrom = terms.payoutDate();
        LocalDate due = terms.firstInstalmentDate();
        for (int n = 0; n < MAX_MONTHS && debt.signum() > 0; n++) {
            BigDecimal special = BigDecimal.ZERO;
            // Events up to the start of the period apply to it.
            while (!pending.isEmpty() && !pending.getFirst().date().isAfter(periodFrom)) {
                Event event = pending.removeFirst();
                switch (event.type()) {
                    case SPECIAL_REPAYMENT -> {
                        BigDecimal amount = event.amount().min(debt);
                        debt = debt.subtract(amount);
                        special = special.add(amount);
                    }
                    case RATE_CHANGE -> {
                        rate = event.interestRate();
                        if (event.instalment() != null) {
                            instalment = event.instalment();
                        }
                    }
                    case DEBT_CORRECTION -> debt = event.amount();
                }
            }
            if (debt.signum() <= 0) {
                lines.add(new Line(due, periodFrom, rate, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        special, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2)));
                break;
            }
            BigDecimal interest = interest(debt, rate, periodFrom, due);
            boolean last = terms.endDate() != null && !due.plusMonths(1).isBefore(terms.endDate().plusDays(1));
            BigDecimal repayment = switch (terms.type()) {
                case ANNUITY -> instalment.subtract(interest).max(BigDecimal.ZERO);
                case REPAYMENT -> terms.repayment();
                case BULLET -> last ? debt : BigDecimal.ZERO;
            };
            if (last || repayment.compareTo(debt) > 0) {
                repayment = debt;
            }
            debt = debt.subtract(repayment);
            lines.add(new Line(due, periodFrom, rate, interest, repayment, special, interest.add(repayment), debt));
            if (last) {
                break;
            }
            periodFrom = due;
            due = terms.firstInstalmentDate().plusMonths(n + 1L);
        }
        return lines;
    }

    /** Interest of a period: a whole month at rate ÷ 12, otherwise by days ÷ 360. */
    static BigDecimal interest(BigDecimal debt, BigDecimal ratePercent, LocalDate from, LocalDate to) {
        BigDecimal rate = ratePercent.divide(HUNDRED, 10, RoundingMode.HALF_UP);
        if (from.plusMonths(1).equals(to)) {
            return debt.multiply(rate).divide(TWELVE, 2, RoundingMode.HALF_UP);
        }
        long days = ChronoUnit.DAYS.between(from, to);
        return debt.multiply(rate).multiply(BigDecimal.valueOf(days)).divide(DAYS, 2, RoundingMode.HALF_UP);
    }

    /**
     * The remaining debt after the last instalment due on or before the day; the principal before the first one
     * (requirement 214, L33).
     */
    public static BigDecimal debtAt(Terms terms, List<Line> lines, LocalDate day) {
        BigDecimal debt = terms.principal();
        for (Line line : lines) {
            if (line.dueDate().isAfter(day)) {
                break;
            }
            debt = line.remainingDebt();
        }
        return debt;
    }

    /** Whether the plan repays the loan: its last line leaves no debt (requirement 214, L33). */
    public static boolean repaid(List<Line> lines) {
        return !lines.isEmpty() && lines.getLast().remainingDebt().signum() == 0;
    }

    /** Interest, repayment (including special repayments) and debt per calendar year of the instalments. */
    public static List<Year> years(Terms terms, List<Line> lines) {
        Map<Integer, BigDecimal[]> years = new TreeMap<>();
        for (Line line : lines) {
            BigDecimal[] v = years.computeIfAbsent(line.dueDate().getYear(),
                    y -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            v[0] = v[0].add(line.interest());
            v[1] = v[1].add(line.repayment()).add(line.specialRepayment());
            v[2] = line.remainingDebt();
        }
        return years.entrySet().stream().map(e -> new Year(e.getKey(), e.getValue()[0], e.getValue()[1],
                e.getValue()[2])).toList();
    }
}
