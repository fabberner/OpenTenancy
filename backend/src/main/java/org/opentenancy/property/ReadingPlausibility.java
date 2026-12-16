package org.opentenancy.property;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Plausibility of a meter reading reported by a tenant (requirement 060, decision 181). Refused: a date in the future,
 * before the lease or not after the last approved reading; a value below the last approved reading; more decimals than
 * the measurement unit has. Warned: a consumption per day more than 2.0 or less than 0.5 times that between the last
 * two approved readings. Pure.
 */
final class ReadingPlausibility {

    static final BigDecimal HIGH = new BigDecimal("2.0");
    static final BigDecimal LOW = new BigDecimal("0.5");
    private static final MathContext PRECISION = new MathContext(20, RoundingMode.HALF_UP);

    /** An approved reading of the meter. */
    record Reading(LocalDate date, BigDecimal value) {
    }

    enum Level {
        OK,
        HIGH,
        LOW,
        NO_HISTORY
    }

    /**
     * The result: validation codes of refusals (empty if accepted), the level and the factor of the consumption per day
     * (3 decimals; null without enough history).
     */
    record Check(List<String> errors, Level level, BigDecimal factor) {

        Check {
            errors = List.copyOf(errors);
        }

        boolean refused() {
            return !errors.isEmpty();
        }

        boolean unusual() {
            return level == Level.HIGH || level == Level.LOW;
        }
    }

    private ReadingPlausibility() {
    }

    /**
     * @param approved approved readings of the meter in any order
     * @param earliest the first day the tenant may report (lease start or move-in)
     */
    static Check check(List<Reading> approved, LocalDate date, BigDecimal value, MeasurementUnit unit,
            LocalDate earliest, LocalDate today) {
        List<Reading> sorted = approved.stream().sorted(Comparator.comparing(Reading::date).reversed()).toList();
        Reading last = sorted.isEmpty() ? null : sorted.get(0);
        List<String> errors = new ArrayList<>();
        if (date.isAfter(today)) {
            errors.add("FutureDate");
        }
        if (earliest != null && date.isBefore(earliest)) {
            errors.add("BeforeLease");
        }
        if (last != null && !date.isAfter(last.date())) {
            errors.add("NotAfterLastReading");
        }
        if (last != null && value.compareTo(last.value()) < 0) {
            errors.add("LowerThanLastReading");
        }
        if (value.stripTrailingZeros().scale() > decimals(unit)) {
            errors.add("TooManyDecimals");
        }
        if (!errors.isEmpty() || sorted.size() < 2) {
            return new Check(errors, Level.NO_HISTORY, null);
        }
        Reading previous = sorted.get(1);
        BigDecimal reference = perDay(previous, last);
        BigDecimal current = perDay(last, new Reading(date, value));
        if (reference.signum() == 0) {
            return new Check(errors, Level.NO_HISTORY, null);
        }
        BigDecimal factor = current.divide(reference, PRECISION).setScale(3, RoundingMode.HALF_UP);
        Level level = factor.compareTo(HIGH) > 0 ? Level.HIGH : factor.compareTo(LOW) < 0 ? Level.LOW : Level.OK;
        return new Check(errors, level, factor);
    }

    /**
     * The check of a value corrected while approving a tenant's reading, or of any value on a given day (requirement
     * 220, gap L29): only the stored readings before the reading date count, there is no lease limit and the reading
     * date counts as "today", so neither a later reading nor a lease date refuses it.
     */
    static Check checkOn(List<Reading> stored, LocalDate date, BigDecimal value, MeasurementUnit unit) {
        return check(stored.stream().filter(r -> r.date().isBefore(date)).toList(), date, value, unit, null, date);
    }

    /** Decimals a reading may have: m³ and kWh three, units (heat cost allocators) none. */
    static int decimals(MeasurementUnit unit) {
        return unit == MeasurementUnit.UNITS ? 0 : 3;
    }

    private static BigDecimal perDay(Reading from, Reading to) {
        long days = ChronoUnit.DAYS.between(from.date(), to.date());
        return to.value().subtract(from.value()).divide(BigDecimal.valueOf(days), PRECISION);
    }
}
