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
 * Consumption of meters in a period (requirement 013, decision 39): reading at the end minus reading at the start;
 * values on days without a reading are interpolated linearly by days between the neighbouring readings, or
 * extrapolated from the two nearest readings outside them. Such values are marked as estimated. The result is
 * rounded to three decimals at the end, HALF_UP.
 *
 * <p>Requirement 213 (decisions 603, 604): every estimated value is reported as a {@link Gap} with the date it was
 * needed for and the days to the meter's nearest real reading; more than {@link #READING_TOLERANCE_DAYS} days away
 * (or no reading of the meter at all) the reading counts as missing.
 */
public final class Consumption {

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    /** A real reading at most this many days from the date it is needed for is enough (decision 604). */
    public static final int READING_TOLERANCE_DAYS = 7;

    private Consumption() {
    }

    /** One reading of a meter. */
    public record Reading(LocalDate date, BigDecimal value) {
    }

    /**
     * A meter with its readings and the days it was in use; {@code from} or {@code to} null: in use before or after
     * the period (installation or removal date unknown or not yet). {@code meterId} and {@code number} name the meter
     * in the gaps; both may be null.
     */
    public record MeterReadings(Long meterId, String number, LocalDate from, LocalDate to, List<Reading> readings) {

        public MeterReadings {
            readings = readings.stream().sorted(Comparator.comparing(Reading::date)).toList();
        }

        public MeterReadings(LocalDate from, LocalDate to, List<Reading> readings) {
            this(null, null, from, to, readings);
        }
    }

    /**
     * Which date of the period a value was needed for: the start ({@code from}) or end ({@code to}) asked for, or
     * the installation or removal of a meter within it.
     */
    public enum Boundary {
        FROM,
        TO,
        INSTALLATION,
        REMOVAL
    }

    /**
     * A value that had to be estimated: the meter, the date, and the days to the meter's nearest real reading
     * ({@code null}: the meter has no reading at all).
     */
    public record Gap(Long meterId, String meterNumber, LocalDate date, Boundary boundary, Long days) {

        /** The reading counts as missing: no real reading within {@link #READING_TOLERANCE_DAYS} days. */
        public boolean missing() {
            return days == null || days > READING_TOLERANCE_DAYS;
        }
    }

    /**
     * @param value consumption, three decimals; {@code null} if it cannot be determined (missing readings)
     * @param estimated at least one value had to be interpolated or extrapolated
     * @param gaps the estimated values (requirement 213)
     */
    public record Result(BigDecimal value, boolean estimated, List<Gap> gaps) {

        public Result {
            gaps = List.copyOf(gaps);
        }

        public Result(BigDecimal value, boolean estimated) {
            this(value, estimated, List.of());
        }

        public boolean missing() {
            return value == null;
        }
    }

    /** Consumption of one meter from the start of {@code from} ... to the reading on {@code to}. */
    public static Result of(List<Reading> readings, LocalDate from, LocalDate to) {
        return ofMeters(List.of(new MeterReadings(null, null, readings)), from, to);
    }

    /**
     * Consumption of meters that replaced each other (or of several meters of the same unit and type): the sum of
     * each meter's consumption within the part of the period it was in use.
     */
    public static Result ofMeters(List<MeterReadings> meters, LocalDate from, LocalDate to) {
        BigDecimal total = BigDecimal.ZERO;
        boolean estimated = false;
        boolean any = false;
        List<Gap> gaps = new ArrayList<>();
        for (MeterReadings meter : meters) {
            LocalDate start = meter.from() == null ? from : latest(from, meter.from());
            LocalDate end = meter.to() == null ? to : earliest(to, meter.to());
            if (start.isAfter(end)) {
                continue;
            }
            Boundary startBoundary = start.equals(from) ? Boundary.FROM : Boundary.INSTALLATION;
            Boundary endBoundary = end.equals(to) ? Boundary.TO : Boundary.REMOVAL;
            if (meter.readings().isEmpty()) {
                // A meter in use without any reading: both its values are missing.
                gaps.add(new Gap(meter.meterId(), meter.number(), start, startBoundary, null));
                gaps.add(new Gap(meter.meterId(), meter.number(), end, endBoundary, null));
                continue;
            }
            Value first = valueAt(meter.readings(), start);
            Value last = valueAt(meter.readings(), end);
            if (first == null || last == null) {
                return new Result(null, true);
            }
            total = total.add(last.value().subtract(first.value()));
            estimated |= first.estimated() || last.estimated();
            if (first.estimated()) {
                gaps.add(new Gap(meter.meterId(), meter.number(), start, startBoundary,
                        nearest(meter.readings(), start)));
            }
            if (last.estimated()) {
                gaps.add(new Gap(meter.meterId(), meter.number(), end, endBoundary, nearest(meter.readings(), end)));
            }
            any = true;
        }
        if (!any) {
            return new Result(null, true);
        }
        return new Result(total.setScale(3, RoundingMode.HALF_UP), estimated, gaps);
    }

    /** Days from the date to the nearest reading, before or after it. */
    private static long nearest(List<Reading> readings, LocalDate date) {
        return readings.stream().mapToLong(r -> Math.abs(ChronoUnit.DAYS.between(r.date(), date))).min()
                .orElseThrow();
    }

    private record Value(BigDecimal value, boolean estimated) {
    }

    /** The value on a day: the reading of that day, interpolated, or extrapolated from the two nearest readings. */
    private static Value valueAt(List<Reading> readings, LocalDate date) {
        Reading before = null;
        Reading after = null;
        for (Reading r : readings) {
            if (r.date().equals(date)) {
                return new Value(r.value(), false);
            }
            if (r.date().isBefore(date)) {
                before = r;
            } else if (after == null) {
                after = r;
            }
        }
        if (readings.size() < 2) {
            return null;
        }
        if (before == null) {
            before = readings.get(0);
            after = readings.get(1);
        } else if (after == null) {
            before = readings.get(readings.size() - 2);
            after = readings.getLast();
        }
        long span = ChronoUnit.DAYS.between(before.date(), after.date());
        long offset = ChronoUnit.DAYS.between(before.date(), date);
        BigDecimal slope = after.value().subtract(before.value()).divide(BigDecimal.valueOf(span), PRECISION);
        return new Value(before.value().add(slope.multiply(BigDecimal.valueOf(offset), PRECISION)), true);
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
