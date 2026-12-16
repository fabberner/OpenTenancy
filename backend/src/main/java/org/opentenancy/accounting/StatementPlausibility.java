package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.opentenancy.accounting.StatementRepository.StoredWarning;

/**
 * Plausibility checks of a statement run (requirement 076, decision 245): changes against the previous year per cost
 * type and lease, cost types without bills, possible duplicate bills, prepayments far from the costs, consumption
 * outliers and let apartments without persons. Warnings only; pure: all data comes in as {@link Input}.
 */
final class StatementPlausibility {

    static final String GROUP = "PLAUSIBILITY";
    static final String COST_CHANGE = "PLAUSIBILITY_COST_CHANGE";
    static final String COST_MISSING = "PLAUSIBILITY_COST_MISSING";
    static final String DUPLICATE_BILL = "PLAUSIBILITY_DUPLICATE_BILL";
    static final String LEASE_CHANGE = "PLAUSIBILITY_LEASE_CHANGE";
    static final String PREPAYMENT_COVERAGE = "PLAUSIBILITY_PREPAYMENT_COVERAGE";
    static final String CONSUMPTION = "PLAUSIBILITY_CONSUMPTION";
    static final String PERSONS_MISSING = "PLAUSIBILITY_PERSONS_MISSING";
    /** Checks 1, 2 and 4 were skipped: no final run of the year before. */
    static final String NO_PREVIOUS = "PLAUSIBILITY_NO_PREVIOUS";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final MathContext PRECISION = MathContext.DECIMAL64;

    private StatementPlausibility() {
    }

    /** Thresholds and switches of an organization; percentages as 25 for 25 %, factors as 2.0. */
    record Settings(BigDecimal costChangePercent, BigDecimal leaseChangePercent, BigDecimal coverageLowPercent,
            BigDecimal coverageHighPercent, BigDecimal consumptionHigh, BigDecimal consumptionLow, int duplicateDays,
            BigDecimal markChangePercent, boolean costChange, boolean costMissing, boolean duplicates,
            boolean leaseChange, boolean coverage, boolean consumption, boolean persons) {

        static final Settings DEFAULTS = new Settings(BigDecimal.valueOf(25), BigDecimal.valueOf(30),
                BigDecimal.valueOf(70), BigDecimal.valueOf(130), new BigDecimal("2.0"), new BigDecimal("0.3"), 7,
                BigDecimal.valueOf(3), true, true, true, true, true, true, true);
    }

    /** A bill with an apportionable amount in the period. */
    record BillFact(long id, long costTypeId, Long vendorId, String invoiceNumber, LocalDate invoiceDate,
            BigDecimal gross) {
    }

    /** The statement of a lease: {@code fullPeriod} if it covers the whole billing period. */
    record LeaseResult(long leaseId, boolean fullPeriod, boolean billed, BigDecimal costs, BigDecimal prepayments) {
    }

    /** The consumption of a unit's meters of a type in the period. */
    record UnitConsumption(long unitId, String meterType, BigDecimal area, BigDecimal consumption) {
    }

    /** A let apartment with 0 persons recorded in the period, while a cost type uses the persons key. */
    record PersonsGap(long unitId, long leaseId) {
    }

    /**
     * {@code previousCosts}: costs per cost type of the previous year's final run, null without one;
     * {@code previousLeaseCosts}: the costs of leases whose statement covered the whole previous year.
     */
    record Input(Map<Long, BigDecimal> costs, Map<Long, BigDecimal> previousCosts, List<BillFact> bills,
            List<LeaseResult> leases, Map<Long, BigDecimal> previousLeaseCosts, List<UnitConsumption> consumption,
            List<PersonsGap> persons) {
    }

    static List<StoredWarning> check(Input in, Settings s) {
        List<StoredWarning> warnings = new ArrayList<>();
        if (in.previousCosts() == null) {
            if (s.costChange() || s.costMissing() || s.leaseChange()) {
                warnings.add(warning(NO_PREVIOUS, null, null, null, Map.of(), List.of(), "NO_PREVIOUS"));
            }
        } else {
            if (s.costChange()) {
                costChanges(in, s, warnings);
            }
            if (s.costMissing()) {
                missing(in, warnings);
            }
            if (s.leaseChange()) {
                leaseChanges(in, s, warnings);
            }
        }
        if (s.duplicates()) {
            duplicates(in, s, warnings);
        }
        if (s.coverage()) {
            coverage(in, s, warnings);
        }
        if (s.consumption()) {
            consumption(in, s, warnings);
        }
        if (s.persons()) {
            for (PersonsGap gap : in.persons()) {
                warnings.add(warning(PERSONS_MISSING, gap.unitId(), gap.leaseId(), null, Map.of(), List.of(),
                        "PERSONS:" + gap.leaseId() + ":" + gap.unitId()));
            }
        }
        return warnings;
    }

    /** 1: more than the threshold above or below the previous year (by cost type ID). */
    private static void costChanges(Input in, Settings s, List<StoredWarning> warnings) {
        new TreeMap<>(in.costs()).forEach((costTypeId, now) -> {
            BigDecimal before = in.previousCosts().get(costTypeId);
            if (before == null || before.signum() == 0 || now.signum() == 0) {
                return;
            }
            BigDecimal change = now.subtract(before).multiply(HUNDRED).divide(before, PRECISION);
            if (change.abs().compareTo(s.costChangePercent()) > 0) {
                warnings.add(warning(COST_CHANGE, null, null, costTypeId, params("amount", now, "previous", before,
                        "percent", change.setScale(1, RoundingMode.HALF_UP)), List.of(), "COST_CHANGE:" + costTypeId));
            }
        });
    }

    /** 2: costs last year, none this year. */
    private static void missing(Input in, List<StoredWarning> warnings) {
        new TreeMap<>(in.previousCosts()).forEach((costTypeId, before) -> {
            BigDecimal now = in.costs().getOrDefault(costTypeId, BigDecimal.ZERO);
            if (before.signum() > 0 && now.signum() == 0) {
                warnings.add(warning(COST_MISSING, null, null, costTypeId, params("previous", before), List.of(),
                        "COST_MISSING:" + costTypeId));
            }
        });
    }

    /** 3: same vendor and amount within the window, or the same vendor and invoice number. */
    private static void duplicates(Input in, Settings s, List<StoredWarning> warnings) {
        List<BillFact> bills = in.bills().stream().sorted(Comparator.comparing(BillFact::invoiceDate)
                .thenComparingLong(BillFact::id)).toList();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < bills.size(); i++) {
            for (int j = i + 1; j < bills.size(); j++) {
                BillFact a = bills.get(i);
                BillFact b = bills.get(j);
                if (!Objects.equals(a.vendorId(), b.vendorId()) || a.vendorId() == null) {
                    continue;
                }
                boolean sameNumber = a.invoiceNumber() != null && !a.invoiceNumber().isBlank()
                        && a.invoiceNumber().strip().equalsIgnoreCase(Objects.toString(b.invoiceNumber(), "").strip());
                boolean sameAmount = a.gross().compareTo(b.gross()) == 0
                        && Math.abs(ChronoUnit.DAYS.between(a.invoiceDate(), b.invoiceDate())) <= s.duplicateDays();
                String subject = "DUPLICATE:" + a.id() + "-" + b.id();
                if ((sameNumber || sameAmount) && seen.add(subject)) {
                    warnings.add(warning(DUPLICATE_BILL, null, null, a.costTypeId(), params("amount", a.gross(),
                            "days", BigDecimal.valueOf(Math.abs(ChronoUnit.DAYS.between(a.invoiceDate(),
                                    b.invoiceDate())))), List.of(a.id(), b.id()), subject));
                }
            }
        }
    }

    /** 4: a lease's costs more than the threshold away from the previous year; whole years only. */
    private static void leaseChanges(Input in, Settings s, List<StoredWarning> warnings) {
        for (LeaseResult lease : in.leases()) {
            BigDecimal before = in.previousLeaseCosts().get(lease.leaseId());
            if (!lease.fullPeriod() || before == null || before.signum() == 0) {
                continue;
            }
            BigDecimal change = lease.costs().subtract(before).multiply(HUNDRED).divide(before, PRECISION);
            if (change.abs().compareTo(s.leaseChangePercent()) > 0) {
                warnings.add(warning(LEASE_CHANGE, null, lease.leaseId(), null, params("amount", lease.costs(),
                        "previous", before, "percent", change.setScale(1, RoundingMode.HALF_UP)), List.of(),
                        "LEASE_CHANGE:" + lease.leaseId()));
            }
        }
    }

    /** 5: prepayments below or above the coverage limits of the costs. */
    private static void coverage(Input in, Settings s, List<StoredWarning> warnings) {
        for (LeaseResult lease : in.leases()) {
            if (!lease.billed() || lease.costs().signum() <= 0) {
                continue;
            }
            BigDecimal percent = lease.prepayments().multiply(HUNDRED).divide(lease.costs(), PRECISION);
            if (percent.compareTo(s.coverageLowPercent()) < 0 || percent.compareTo(s.coverageHighPercent()) > 0) {
                warnings.add(warning(PREPAYMENT_COVERAGE, null, lease.leaseId(), null, params("amount", lease.costs(),
                        "prepayments", lease.prepayments(), "percent", percent.setScale(1, RoundingMode.HALF_UP)),
                        List.of(), "COVERAGE:" + lease.leaseId()));
            }
        }
    }

    /** 6: consumption per m² above or below the factors of the property average (units with readings). */
    private static void consumption(Input in, Settings s, List<StoredWarning> warnings) {
        Map<String, List<UnitConsumption>> byType = new LinkedHashMap<>();
        in.consumption().stream().filter(c -> c.consumption() != null && c.area() != null && c.area().signum() > 0)
                .forEach(c -> byType.computeIfAbsent(c.meterType(), k -> new ArrayList<>()).add(c));
        byType.forEach((type, units) -> {
            if (units.size() < 2) {
                return;
            }
            BigDecimal average = units.stream().map(StatementPlausibility::perSqm).reduce(BigDecimal.ZERO,
                    BigDecimal::add).divide(BigDecimal.valueOf(units.size()), PRECISION);
            if (average.signum() == 0) {
                return;
            }
            for (UnitConsumption unit : units) {
                BigDecimal factor = perSqm(unit).divide(average, PRECISION);
                if (factor.compareTo(s.consumptionHigh()) > 0 || factor.compareTo(s.consumptionLow()) < 0) {
                    Map<String, String> params = params("perSqm", perSqm(unit).setScale(3, RoundingMode.HALF_UP),
                            "average", average.setScale(3, RoundingMode.HALF_UP), "factor",
                            factor.setScale(2, RoundingMode.HALF_UP));
                    params.put("meterType", type);
                    warnings.add(warning(CONSUMPTION, unit.unitId(), null, null, params, List.of(),
                            "CONSUMPTION:" + unit.unitId() + ":" + type));
                }
            }
        });
    }

    private static BigDecimal perSqm(UnitConsumption unit) {
        return unit.consumption().divide(unit.area(), PRECISION);
    }

    private static Map<String, String> params(Object... pairs) {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            params.put((String) pairs[i], ((BigDecimal) pairs[i + 1]).toPlainString());
        }
        return params;
    }

    private static StoredWarning warning(String code, Long unitId, Long leaseId, Long costTypeId,
            Map<String, String> params, List<Long> billIds, String subject) {
        return new StoredWarning(code, unitId, leaseId, costTypeId, GROUP, params, billIds, subject);
    }
}
