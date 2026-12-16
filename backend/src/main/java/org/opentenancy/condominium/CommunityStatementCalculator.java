package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The allocation of the WEG annual statement (requirement 030, decisions 108-110), pure: every line is split into the
 * units by its basis per unit (co-ownership shares, units, area, consumption, direct amounts or the HeizkostenV
 * shares), each unit's part rounded half-up to cents and the rounding difference given to the unit with the largest
 * basis. A line with a key change during the year has one part per key, split by days beforehand. Per unit the
 * settlement amount is the allocated total minus the advances due (Soll).
 */
final class CommunityStatementCalculator {

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    private CommunityStatementCalculator() {
    }

    /** How a line is distributed. */
    enum StatementKey {
        CO_OWNERSHIP_SHARE,
        UNITS,
        AREA,
        CONSUMPTION,
        DIRECT,
        HEATING_COSTS
    }

    enum LineKind {
        /** Costs of a cost type paid in the year. */
        COST,
        /** Management fee as in the budget. */
        FEE,
        /** Reserve contribution as due in the budget. */
        RESERVE
    }

    /**
     * A part of a line with one key: its amount, of which apportionable to tenants and labour costs (§ 35a), and the
     * basis of every taking part unit (units without basis are left out).
     */
    record Part(StatementKey key, BigDecimal amount, BigDecimal apportionable, BigDecimal laborCost,
            Map<Long, BigDecimal> basis) {

        Part {
            basis = Map.copyOf(basis);
        }
    }

    record LineInput(String id, LineKind kind, Long costTypeId, Long reserveId, String label, List<Part> parts) {

        LineInput {
            parts = List.copyOf(parts);
        }
    }

    /** Advances (house money) due in the year and paid on them. */
    record Advances(BigDecimal due, BigDecimal paid) {
    }

    record Input(List<Long> unitIds, List<LineInput> lines, Map<Long, Advances> advances) {

        Input {
            unitIds = List.copyOf(unitIds);
            lines = List.copyOf(lines);
            advances = Map.copyOf(advances);
        }
    }

    /** The part of one unit in one line. */
    record UnitLine(String lineId, BigDecimal basis, BigDecimal totalBasis, BigDecimal amount,
            BigDecimal apportionable, BigDecimal laborCost) {
    }

    record UnitResult(long unitId, List<UnitLine> lines, BigDecimal allocatedTotal, BigDecimal advancesDue,
            BigDecimal advancesPaid, BigDecimal settlement, BigDecimal apportionable, BigDecimal laborCost) {
    }

    /** {@code undistributed}: no unit has a basis for a part, its amount is not allocated. */
    record LineResult(String id, LineKind kind, Long costTypeId, Long reserveId, String label, BigDecimal amount,
            BigDecimal apportionable, BigDecimal laborCost, List<StatementKey> keys, BigDecimal totalBasis,
            boolean undistributed) {
    }

    record Result(List<LineResult> lines, List<UnitResult> units, BigDecimal allocatedTotal, BigDecimal advancesDue,
            BigDecimal advancesPaid, BigDecimal settlement) {
    }

    static Result calculate(Input input) {
        Map<Long, List<UnitLine>> perUnit = new LinkedHashMap<>();
        input.unitIds().forEach(id -> perUnit.put(id, new ArrayList<>()));
        List<LineResult> lines = new ArrayList<>();
        for (LineInput line : input.lines()) {
            Map<Long, BigDecimal[]> sums = new LinkedHashMap<>();
            Map<Long, BigDecimal[]> bases = new LinkedHashMap<>();
            BigDecimal amount = BigDecimal.ZERO;
            BigDecimal apportionable = BigDecimal.ZERO;
            BigDecimal labor = BigDecimal.ZERO;
            boolean undistributed = false;
            BigDecimal firstTotal = null;
            List<StatementKey> keys = new ArrayList<>();
            for (Part part : line.parts()) {
                amount = amount.add(part.amount());
                apportionable = apportionable.add(part.apportionable());
                labor = labor.add(part.laborCost());
                if (!keys.contains(part.key())) {
                    keys.add(part.key());
                }
                Map<Long, BigDecimal> basis = new LinkedHashMap<>();
                input.unitIds().forEach(id -> {
                    BigDecimal b = part.basis().get(id);
                    if (b != null && b.signum() > 0) {
                        basis.put(id, b);
                    }
                });
                BigDecimal total = basis.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                firstTotal = firstTotal == null ? total : firstTotal;
                if (total.signum() == 0) {
                    undistributed = undistributed || part.amount().signum() != 0;
                    continue;
                }
                Map<Long, BigDecimal> amounts = distribute(part.amount(), basis);
                Map<Long, BigDecimal> apportionables = distribute(part.apportionable(), basis);
                Map<Long, BigDecimal> labors = distribute(part.laborCost(), basis);
                basis.forEach((id, b) -> {
                    BigDecimal[] s = sums.computeIfAbsent(id, k -> zeros());
                    s[0] = s[0].add(amounts.get(id));
                    s[1] = s[1].add(apportionables.get(id));
                    s[2] = s[2].add(labors.get(id));
                    // Several parts (key change): the basis shown is the one of the first part.
                    bases.putIfAbsent(id, new BigDecimal[] {b, total});
                });
            }
            sums.forEach((id, s) -> {
                BigDecimal[] bt = bases.get(id);
                perUnit.get(id).add(new UnitLine(line.id(), bt[0], bt[1], s[0], s[1], s[2]));
            });
            lines.add(new LineResult(line.id(), line.kind(), line.costTypeId(), line.reserveId(), line.label(),
                    amount, apportionable, labor, List.copyOf(keys), firstTotal == null ? BigDecimal.ZERO : firstTotal,
                    undistributed));
        }

        List<UnitResult> units = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO;
        BigDecimal due = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (Map.Entry<Long, List<UnitLine>> entry : perUnit.entrySet()) {
            List<UnitLine> unitLines = entry.getValue();
            BigDecimal total = unitLines.stream().map(UnitLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal apportionable = unitLines.stream().map(UnitLine::apportionable)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal labor = unitLines.stream().map(UnitLine::laborCost).reduce(BigDecimal.ZERO, BigDecimal::add);
            Advances advances = input.advances().getOrDefault(entry.getKey(),
                    new Advances(BigDecimal.ZERO, BigDecimal.ZERO));
            units.add(new UnitResult(entry.getKey(), List.copyOf(unitLines), total, advances.due(), advances.paid(),
                    total.subtract(advances.due()), apportionable, labor));
            allocated = allocated.add(total);
            due = due.add(advances.due());
            paid = paid.add(advances.paid());
        }
        return new Result(List.copyOf(lines), List.copyOf(units), allocated, due, paid, allocated.subtract(due));
    }

    /**
     * Splits the amount by the basis (all positive): each part rounded half-up to cents, the rounding difference to
     * the unit with the largest basis (the first of equal ones), as for owner statements and special levies.
     */
    static Map<Long, BigDecimal> distribute(BigDecimal amount, Map<Long, BigDecimal> basis) {
        BigDecimal total = basis.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        BigDecimal sum = BigDecimal.ZERO;
        Long largest = null;
        for (Map.Entry<Long, BigDecimal> e : basis.entrySet()) {
            BigDecimal part = amount.multiply(e.getValue()).divide(total, PRECISION).setScale(2,
                    RoundingMode.HALF_UP);
            result.put(e.getKey(), part);
            sum = sum.add(part);
            if (largest == null || e.getValue().compareTo(basis.get(largest)) > 0) {
                largest = e.getKey();
            }
        }
        BigDecimal difference = amount.setScale(2, RoundingMode.HALF_UP).subtract(sum);
        if (largest != null && difference.signum() != 0) {
            result.put(largest, result.get(largest).add(difference));
        }
        return result;
    }

    /** Splits an amount by days (key change during the year), rounded to cents, the difference in the last part. */
    static List<BigDecimal> splitByDays(BigDecimal amount, List<Long> days) {
        long total = days.stream().mapToLong(Long::longValue).sum();
        List<BigDecimal> parts = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < days.size(); i++) {
            BigDecimal part = i == days.size() - 1 ? amount.subtract(sum)
                    : amount.multiply(BigDecimal.valueOf(days.get(i)))
                            .divide(BigDecimal.valueOf(total), PRECISION).setScale(2, RoundingMode.HALF_UP);
            parts.add(part);
            sum = sum.add(part);
        }
        return parts;
    }

    /** Reserve at the end of the year: opening + contributions due − withdrawals (decision 109). */
    static BigDecimal reserveClosing(BigDecimal opening, BigDecimal contributions, BigDecimal withdrawals) {
        return opening.add(contributions).subtract(withdrawals);
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }
}
