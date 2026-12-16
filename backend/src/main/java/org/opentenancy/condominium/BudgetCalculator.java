package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * House money of a budget (requirement 029, decision 105). Pure: per line the unit's share is
 * {@code amount × unit basis ÷ total basis} (co-ownership share, one per unit, or area); the shares of all lines are
 * added, divided by twelve and rounded HALF_UP to cents per month; the year total of a unit is twelve months. The
 * rounding differences of the year stay with the community and show up in the annual statement.
 */
final class BudgetCalculator {

    private static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final BigDecimal MONTHS = BigDecimal.valueOf(12);

    private BudgetCalculator() {
    }

    enum Key {
        CO_OWNERSHIP_SHARE,
        UNITS,
        AREA
    }

    record Line(long id, BigDecimal amount, Key key) {
    }

    /** A unit with its co-ownership share and area (either may be missing). */
    record UnitInput(long unitId, BigDecimal share, BigDecimal area) {
    }

    /** {@code lines}: the unit's unrounded share per budget line, by line ID. */
    record UnitAmount(long unitId, Map<Long, BigDecimal> lines, BigDecimal monthly, BigDecimal yearTotal) {
    }

    enum WarningCode {
        /** No unit has a basis for the key of a line; the line cannot be distributed. */
        ZERO_BASIS
    }

    record Warning(WarningCode code, long lineId) {
    }

    record Result(List<UnitAmount> units, BigDecimal monthlyTotal, BigDecimal yearTotal, List<Warning> warnings) {
    }

    static Result calculate(List<Line> lines, List<UnitInput> units) {
        List<Warning> warnings = new ArrayList<>();
        Map<Long, Map<Long, BigDecimal>> shares = new LinkedHashMap<>();
        units.forEach(u -> shares.put(u.unitId(), new LinkedHashMap<>()));
        for (Line line : lines) {
            BigDecimal total = units.stream().map(u -> basis(u, line.key())).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (total.signum() == 0) {
                if (line.amount().signum() != 0) {
                    warnings.add(new Warning(WarningCode.ZERO_BASIS, line.id()));
                }
                continue;
            }
            for (UnitInput unit : units) {
                shares.get(unit.unitId()).put(line.id(),
                        line.amount().multiply(basis(unit, line.key()), PRECISION).divide(total, PRECISION));
            }
        }
        List<UnitAmount> result = new ArrayList<>();
        BigDecimal monthlyTotal = BigDecimal.ZERO;
        for (UnitInput unit : units) {
            Map<Long, BigDecimal> own = shares.get(unit.unitId());
            BigDecimal year = own.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal monthly = year.divide(MONTHS, 2, RoundingMode.HALF_UP);
            monthlyTotal = monthlyTotal.add(monthly);
            result.add(new UnitAmount(unit.unitId(), own, monthly, monthly.multiply(MONTHS)));
        }
        return new Result(result, monthlyTotal, monthlyTotal.multiply(MONTHS), warnings);
    }

    static BigDecimal basis(UnitInput unit, Key key) {
        BigDecimal value = switch (key) {
            case CO_OWNERSHIP_SHARE -> unit.share();
            case UNITS -> BigDecimal.ONE;
            case AREA -> unit.area();
        };
        return value == null ? BigDecimal.ZERO : value;
    }
}
