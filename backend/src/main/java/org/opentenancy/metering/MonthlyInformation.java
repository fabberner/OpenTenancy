package org.opentenancy.metering;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.opentenancy.metering.MeteringRepository.ConsumptionValue;
import org.opentenancy.metering.MeteringRepository.UnitMonth;

/**
 * The monthly consumption information of a unit (§ 6a HeizkostenV, requirement 183, decision 524): per service the
 * consumption of the month compared with the previous month, the same month of the previous year and the average
 * user (benchmark of the metering company), with notes for estimated, faulty or not converted values.
 */
public record MonthlyInformation(YearMonth period, List<Line> lines) {

    /**
     * One service. Changes are whole percent, rounded half up, null when the value to compare with is missing or 0.
     */
    public record Line(MeteredService service, UnitOfMeasure unitOfMeasure, boolean converted, BigDecimal amount,
            BigDecimal previousMonth, Integer changeToPreviousMonth, BigDecimal previousYear,
            Integer changeToPreviousYear, BigDecimal benchmark, Integer changeToBenchmark, boolean estimated,
            boolean errors, List<String> remarkCodes) {

        /** Heat cost allocator units without conversion to kWh: shown as units with a note. */
        public boolean notConverted() {
            return unitOfMeasure == UnitOfMeasure.HCU;
        }
    }

    public boolean empty() {
        return lines.isEmpty();
    }

    /** The information for {@code period} from the stored months of the unit (at least 13 months back). */
    static MonthlyInformation of(YearMonth period, List<UnitMonth> months) {
        List<Line> lines = new ArrayList<>();
        months.stream().filter(m -> m.period().equals(period))
                .sorted(Comparator.comparing((UnitMonth m) -> m.value().service()))
                .forEach(m -> {
                    ConsumptionValue value = m.value();
                    BigDecimal previousMonth = amount(months, period.minusMonths(1), value);
                    BigDecimal previousYear = amount(months, period.minusYears(1), value);
                    BigDecimal amount = value.errors() ? null : value.amount();
                    lines.add(new Line(value.service(), value.unitOfMeasure(), value.converted(), amount,
                            previousMonth, change(amount, previousMonth), previousYear, change(amount, previousYear),
                            value.benchmark(), change(amount, value.benchmark()), value.estimated(),
                            value.errors() || value.amount() == null, value.remarkCodes()));
                });
        return new MonthlyInformation(period, List.copyOf(lines));
    }

    /** The amount of the same service and unit of measure in another month, if it was valid. */
    private static BigDecimal amount(List<UnitMonth> months, YearMonth period, ConsumptionValue like) {
        return months.stream()
                .filter(m -> m.period().equals(period) && m.value().service() == like.service()
                        && m.value().unitOfMeasure() == like.unitOfMeasure() && !m.value().errors())
                .map(m -> m.value().amount()).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** (amount − base) ÷ base in whole percent. */
    static Integer change(BigDecimal amount, BigDecimal base) {
        if (amount == null || base == null || base.signum() == 0) {
            return null;
        }
        return amount.subtract(base).multiply(BigDecimal.valueOf(100)).divide(base, 0, RoundingMode.HALF_UP)
                .intValueExact();
    }
}
