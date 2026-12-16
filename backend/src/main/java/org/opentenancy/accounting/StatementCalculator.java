package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.opentenancy.property.Consumption;

/**
 * Calculates the utility statements of a property for a billing period (requirement 015, decisions 35–46). Pure: all
 * data comes in as {@link Input}, nothing is read or written.
 *
 * <p>Each participating unit's period is split into segments: occupied by a lease or vacant. Every cost (sum of the
 * bill shares of a cost type and bill scope) is distributed over the segments by the basis of its key; a lease gets
 * {@code cost × lease basis ÷ total basis}, the owner the vacant segments' part. Lines are rounded HALF_UP to cents
 * (decision 46). Costs with the key DIRECT come from the metering service (requirement 014) unchanged. A mixed key
 * (requirement 074) splits the cost by its percentages first; each part is distributed by its own key and gives a
 * line of its own with the percentage.
 */
final class StatementCalculator {

    private static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private StatementCalculator() {
    }

    /** How a unit takes part with the scopes ALL, RESIDENTIAL and COMMERCIAL (decision 37). */
    enum UnitKind {
        RESIDENTIAL,
        COMMERCIAL,
        OTHER
    }

    /** A value valid from/to a day; {@code null} bounds are open. */
    record DatedValue(LocalDate from, LocalDate to, BigDecimal value) {

        boolean covers(LocalDate day) {
            return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
        }
    }

    record UnitInput(long id, UnitKind kind, long buildingId, BigDecimal area, List<DatedValue> coOwnershipShares) {

        UnitInput {
            coOwnershipShares = List.copyOf(coOwnershipShares);
        }
    }

    /** Number of persons of a lease from a day on. */
    record PersonsFrom(LocalDate from, int persons) {
    }

    /**
     * A lease overlapping the period. {@code billed}: it has prepayments and gets a statement (decision 43);
     * {@code continues}: it lasts beyond the period, so a new prepayment is proposed (decision 45);
     * {@code prepaymentsFromLease}: part of the prepayments are the agreed ones of months before the accounting start
     * (decision 127).
     */
    record LeaseInput(long leaseId, List<Long> unitIds, LocalDate from, LocalDate to, List<PersonsFrom> persons,
            boolean billed, BigDecimal prepayments, boolean continues, boolean prepaymentsFromLease) {

        LeaseInput {
            unitIds = List.copyOf(unitIds);
            persons = persons.stream().sorted(Comparator.comparing(PersonsFrom::from)).toList();
        }

        LeaseInput(long leaseId, List<Long> unitIds, LocalDate from, LocalDate to, List<PersonsFrom> persons,
                boolean billed, BigDecimal prepayments, boolean continues) {
            this(leaseId, unitIds, from, to, persons, billed, prepayments, continues, false);
        }
    }

    /**
     * Costs of a cost type within one bill scope ({@code buildingId} or {@code unitId}, both null for the whole
     * property): the period shares of the bills (requirement 012) and the rule that applies.
     */
    record CostInput(long costTypeId, AllocationKey key, UnitScope scope, Set<Long> selectedUnitIds, String meterType,
            Long buildingId, Long unitId, BigDecimal amount, BigDecimal laborCost, List<KeyPart> parts) {

        CostInput {
            selectedUnitIds = Set.copyOf(selectedUnitIds);
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        CostInput(long costTypeId, AllocationKey key, UnitScope scope, Set<Long> selectedUnitIds, String meterType,
                Long buildingId, Long unitId, BigDecimal amount, BigDecimal laborCost) {
            this(costTypeId, key, scope, selectedUnitIds, meterType, buildingId, unitId, amount, laborCost, List.of());
        }
    }

    /** A part of a mixed key (requirement 074, decision 243): a key with its meter type and percentage. */
    record KeyPart(AllocationKey key, String meterType, BigDecimal percent) {
    }

    /** An amount of the metering service for a unit and occupant (lease, or null for vacancy). */
    record ExternalShareInput(long costTypeId, long unitId, Long leaseId, BigDecimal amount, BigDecimal laborCost) {
    }

    /** Consumption of the meters of a unit and type in a period (requirement 013). */
    @FunctionalInterface
    interface ConsumptionSource {
        Consumption.Result consumption(long unitId, String meterType, LocalDate from, LocalDate to);
    }

    /**
     * The heating of the property per HeizkostenV (requirement 028), if set up: the costs of all cost types with the
     * key HEATING_COSTS (fuel of oil and pellets valued from the stock), shown under {@code costTypeId}; per unit
     * the heated area and which meters it has. {@code warnings}: found while preparing (e.g. missing fuel stock).
     */
    record HeatingInput(long costTypeId, HeatingCostCalculator.Setup setup, HeatingCostCalculator.Costs costs,
            String heatingMeterType, BigDecimal hotWaterHeatMeterKwh, Map<Long, UnitHeating> units,
            List<WarningCode> warnings) {

        HeatingInput {
            units = Map.copyOf(units);
            warnings = List.copyOf(warnings);
        }
    }

    /** {@code heatingEstimated}/{@code hotWaterEstimated}: readings estimated by hand in the period (§ 9a). */
    record UnitHeating(BigDecimal heatedArea, boolean hasHeatingMeter, boolean hasHotWaterMeter,
            boolean heatingEstimated, boolean hotWaterEstimated) {
    }

    record Input(LocalDate periodFrom, LocalDate periodTo, List<UnitInput> units, List<LeaseInput> leases,
            List<CostInput> costs, List<ExternalShareInput> externalShares, ConsumptionSource consumption,
            HeatingInput heating) {

        Input {
            units = List.copyOf(units);
            leases = List.copyOf(leases);
            costs = List.copyOf(costs);
            externalShares = List.copyOf(externalShares);
        }

        Input(LocalDate periodFrom, LocalDate periodTo, List<UnitInput> units, List<LeaseInput> leases,
                List<CostInput> costs, List<ExternalShareInput> externalShares, ConsumptionSource consumption) {
            this(periodFrom, periodTo, units, leases, costs, externalShares, consumption, null);
        }
    }

    /**
     * One line of a statement. {@code basis} and {@code totalBasis} are in key units × days (area, persons, units,
     * co-ownership shares), in consumption units for CONSUMPTION and in euros for DIRECT.
     */
    record Line(long costTypeId, AllocationKey key, Long buildingId, Long unitId, BigDecimal totalAmount,
            BigDecimal totalBasis, BigDecimal basis, long days, BigDecimal amount, BigDecimal laborCost,
            HeatingDetails heating, BigDecimal percent) {

        Line(long costTypeId, AllocationKey key, Long buildingId, Long unitId, BigDecimal totalAmount,
                BigDecimal totalBasis, BigDecimal basis, long days, BigDecimal amount, BigDecimal laborCost,
                HeatingDetails heating) {
            this(costTypeId, key, buildingId, unitId, totalAmount, totalBasis, basis, days, amount, laborCost, heating,
                    null);
        }

        Line(long costTypeId, AllocationKey key, Long buildingId, Long unitId, BigDecimal totalAmount,
                BigDecimal totalBasis, BigDecimal basis, long days, BigDecimal amount, BigDecimal laborCost) {
            this(costTypeId, key, buildingId, unitId, totalAmount, totalBasis, basis, days, amount, laborCost, null);
        }
    }

    /**
     * The heating part of a statement (requirement 028): own area, allocator units and hot water m³, the four parts
     * rounded to cents, the gross amount, the CO₂ costs in it and the landlord's share of them; the line's amount is
     * gross minus landlord share.
     */
    record HeatingDetails(BigDecimal area, BigDecimal heatingUnits, BigDecimal hotWaterM3,
            BigDecimal heatingConsumption, BigDecimal heatingArea, BigDecimal hotWaterConsumption,
            BigDecimal hotWaterArea, BigDecimal gross, BigDecimal co2Costs, Integer co2TenantPercent,
            BigDecimal co2LandlordShare) {
    }

    /** A statement of a lease, or of the owner's vacancy ({@code leaseId} null). */
    record Statement(Long leaseId, LocalDate from, LocalDate to, List<Line> lines, BigDecimal totalCosts,
            BigDecimal prepayments, BigDecimal balance, BigDecimal laborCost, BigDecimal proposedPrepayment,
            boolean billed) {
    }

    enum WarningCode {
        /** No unit takes part in the cost type (scope or rule); the owner bears it. */
        NO_PARTICIPATING_UNITS,
        /** The basis of all units is zero; the owner bears the cost. */
        ZERO_BASIS,
        MISSING_AREA,
        MISSING_PERSONS,
        MISSING_CO_OWNERSHIP_SHARE,
        /** No readings for a unit; its consumption counts as zero. */
        MISSING_CONSUMPTION,
        /** Readings missing on move-in, move-out or the period boundaries; interpolated by days (decision 39). */
        ESTIMATED_CONSUMPTION,
        /**
         * A reading needed at the start, the end, a change of occupant, a removal or an installation is more than 7
         * days from the meter's nearest real reading (requirement 213, decisions 603, 604); the value is still
         * interpolated by days. Params: {@code meterId}, {@code meter} (number), {@code date}, {@code kind}.
         */
        READING_MISSING,
        /** Bills of a cost type with the key DIRECT, but no amounts of the metering service. */
        MISSING_EXTERNAL_SHARES,
        /** Costs with the key HEATING_COSTS, but no heating setup of the property; the owner bears them. */
        HEATING_SETUP_MISSING,
        /** Oil or pellets without opening or closing stock: the fuel bills of the period are taken as they are. */
        FUEL_STOCK_MISSING,
        /** Heating per HeizkostenV (requirement 028); see {@link HeatingCostCalculator.WarningCode}. */
        HOT_WATER_FORMULA,
        FUEL_ENERGY_MISSING,
        INTERIM_READING_MISSING,
        ESTIMATES_OVER_25_PERCENT,
        CO2_MISSING,
        UNIT_WITHOUT_HEATING_METER,
        /** Months before the accounting start: the prepayments agreed in the lease count (decision 127). */
        PREPAYMENTS_FROM_LEASE
    }

    /** {@code params}: details without personal data, e.g. the meter and date of a missing reading. */
    record Warning(WarningCode code, Long unitId, Long leaseId, Long costTypeId, Map<String, String> params) {

        Warning {
            params = params == null ? Map.of() : Map.copyOf(params);
        }

        Warning(WarningCode code, Long unitId, Long leaseId, Long costTypeId) {
            this(code, unitId, leaseId, costTypeId, Map.of());
        }
    }

    /** What a missing reading was needed for (requirement 213). */
    enum ReadingKind {
        START,
        END,
        CHANGE,
        REMOVAL,
        INSTALLATION
    }

    /** {@code heating}: the steps of the heating calculation, if there was one. */
    record Result(List<Statement> statements, List<Warning> warnings, HeatingCostCalculator.Steps heating) {

        Result(List<Statement> statements, List<Warning> warnings) {
            this(statements, warnings, null);
        }
    }

    /** A part of the period of a unit: occupied by a lease or vacant ({@code leaseId} null). */
    private record Segment(UnitInput unit, Long leaseId, LocalDate from, LocalDate to) {

        long days() {
            return PeriodShare.days(from, to);
        }
    }

    private record Share(Long leaseId, BigDecimal basis, long days) {
    }

    static Result calculate(Input input) {
        List<Warning> warnings = new ArrayList<>();
        List<Segment> segments = segments(input);
        Map<Long, LeaseInput> leases = new LinkedHashMap<>();
        input.leases().forEach(l -> leases.put(l.leaseId(), l));
        Map<Long, List<Line>> lines = new LinkedHashMap<>();
        leases.keySet().forEach(id -> lines.put(id, new ArrayList<>()));
        List<Line> ownerLines = new ArrayList<>();

        HeatingCostCalculator.Steps heatingSteps = null;
        List<CostInput> heatingCosts = input.costs().stream().filter(c -> c.key() == AllocationKey.HEATING_COSTS)
                .toList();
        if (input.heating() != null) {
            heatingSteps = heating(input, segments, leases, warnings, lines, ownerLines);
        } else if (heatingCosts.stream().anyMatch(c -> c.amount().signum() != 0)) {
            for (CostInput cost : heatingCosts) {
                warnings.add(new Warning(WarningCode.HEATING_SETUP_MISSING, null, null, cost.costTypeId()));
                ownerLines.add(line(cost, cost.amount(), BigDecimal.ZERO, BigDecimal.ZERO, 0, cost.amount(),
                        cost.laborCost()));
            }
        }
        for (CostInput cost : input.costs()) {
            if (cost.key() == AllocationKey.HEATING_COSTS) {
                continue;
            }
            if (cost.key() == AllocationKey.DIRECT) {
                boolean hasShares = input.externalShares().stream()
                        .anyMatch(s -> s.costTypeId() == cost.costTypeId());
                if (!hasShares && cost.amount().signum() != 0) {
                    warnings.add(new Warning(WarningCode.MISSING_EXTERNAL_SHARES, null, null, cost.costTypeId()));
                }
                continue;
            }
            if (cost.key() == AllocationKey.MIXED) {
                for (CostInput part : parts(cost)) {
                    distribute(input, part, segments, leases, warnings, lines, ownerLines);
                }
                continue;
            }
            distribute(input, cost, segments, leases, warnings, lines, ownerLines);
        }
        direct(input, lines, ownerLines);

        List<Statement> statements = new ArrayList<>();
        for (LeaseInput lease : leases.values()) {
            if (lease.billed() && lease.prepaymentsFromLease()) {
                warnings.add(new Warning(WarningCode.PREPAYMENTS_FROM_LEASE, null, lease.leaseId(), null));
            }
            List<Line> leaseLines = lines.get(lease.leaseId());
            BigDecimal total = sum(leaseLines, Line::amount);
            BigDecimal prepayments = lease.prepayments().setScale(2, RoundingMode.HALF_UP);
            BigDecimal proposal = lease.continues()
                    ? total.divide(TWELVE, 0, RoundingMode.CEILING).setScale(2, RoundingMode.UNNECESSARY)
                    : null;
            statements.add(new Statement(lease.leaseId(), latest(lease.from(), input.periodFrom()),
                    earliest(lease.to(), input.periodTo()), leaseLines, total, prepayments,
                    total.subtract(prepayments), sum(leaseLines, Line::laborCost), proposal, lease.billed()));
        }
        if (ownerLines.stream().anyMatch(l -> l.amount().signum() != 0)) {
            BigDecimal total = sum(ownerLines, Line::amount);
            statements.add(new Statement(null, input.periodFrom(), input.periodTo(), ownerLines, total,
                    BigDecimal.ZERO.setScale(2), total, sum(ownerLines, Line::laborCost), null, false));
        }
        return new Result(statements, warnings.stream().distinct().toList(), heatingSteps);
    }

    /**
     * Heating per HeizkostenV: each unit's occupied and vacant segments with their consumption, the calculation, and
     * one line per lease (all its units) and the vacancy on the owner's line.
     */
    private static HeatingCostCalculator.Steps heating(Input input, List<Segment> segments,
            Map<Long, LeaseInput> leases, List<Warning> warnings, Map<Long, List<Line>> lines,
            List<Line> ownerLines) {
        HeatingInput heating = input.heating();
        heating.warnings().forEach(code -> warnings.add(new Warning(code, null, null, heating.costTypeId())));
        List<HeatingCostCalculator.UnitInput> units = new ArrayList<>();
        Map<Long, Boolean> commercialLeases = new LinkedHashMap<>();
        for (UnitInput unit : input.units()) {
            UnitHeating own = heating.units().get(unit.id());
            if (own == null || unit.kind() == UnitKind.OTHER) {
                continue;
            }
            List<Segment> unitSegments = segments.stream().filter(s -> s.unit().id() == unit.id()).toList();
            List<HeatingCostCalculator.Occupancy> occupancies = new ArrayList<>();
            boolean interimMissing = false;
            for (Segment segment : unitSegments) {
                Consumption.Result heat = own.hasHeatingMeter()
                        ? segmentConsumption(input, unit.id(), heating.heatingMeterType(), segment) : null;
                Consumption.Result water = own.hasHotWaterMeter()
                        ? segmentConsumption(input, unit.id(), "HOT_WATER", segment) : null;
                readingGaps(input, unit.id(), heat, warnings);
                readingGaps(input, unit.id(), water, warnings);
                boolean innerStart = !segment.from().equals(input.periodFrom());
                boolean innerEnd = !segment.to().equals(input.periodTo());
                if ((innerStart || innerEnd) && unitSegments.size() > 1
                        && ((heat != null && heat.estimated()) || (water != null && water.estimated()))) {
                    interimMissing = interimMissing || !periodEstimated(input, unit.id(), heating, own);
                }
                boolean commercial = segment.leaseId() != null && unit.kind() == UnitKind.COMMERCIAL;
                if (segment.leaseId() != null) {
                    commercialLeases.merge(segment.leaseId(), commercial, Boolean::logicalOr);
                }
                occupancies.add(new HeatingCostCalculator.Occupancy(segment.leaseId(), commercial, segment.from(),
                        segment.to(), value(heat), value(water)));
            }
            units.add(new HeatingCostCalculator.UnitInput(unit.id(), unit.kind() == UnitKind.RESIDENTIAL,
                    own.heatedArea(), own.hasHeatingMeter(), own.hasHotWaterMeter(), own.heatingEstimated(),
                    own.hotWaterEstimated(), interimMissing, occupancies));
        }
        HeatingCostCalculator.Result result = HeatingCostCalculator.calculate(new HeatingCostCalculator.Input(
                input.periodFrom(), input.periodTo(), heating.setup(), heating.costs(),
                heating.hotWaterHeatMeterKwh(), units));
        result.warnings().forEach(w -> warnings.add(new Warning(WarningCode.valueOf(w.code().name()), w.unitId(),
                null, heating.costTypeId())));

        Map<Long, List<HeatingCostCalculator.Share>> byLease = new LinkedHashMap<>();
        List<HeatingCostCalculator.Share> vacancy = new ArrayList<>();
        for (HeatingCostCalculator.Share share : result.shares()) {
            if (share.leaseId() == null || !leases.containsKey(share.leaseId())) {
                vacancy.add(share);
            } else {
                byLease.computeIfAbsent(share.leaseId(), k -> new ArrayList<>()).add(share);
            }
        }
        BigDecimal total = heating.costs().total().setScale(2, RoundingMode.HALF_UP);
        BigDecimal area = result.steps().heatedArea();
        byLease.forEach((leaseId, shares) -> lines.get(leaseId).add(heatingLine(heating.costTypeId(), total, area,
                shares, false)));
        if (vacancy.stream().anyMatch(s -> s.gross().signum() != 0)) {
            ownerLines.add(heatingLine(heating.costTypeId(), total, area, vacancy, true));
        }
        return result.steps();
    }

    /** One line of the shares of a lease (or the vacancy): the parts summed, amount = gross − landlord's CO₂ share. */
    private static Line heatingLine(long costTypeId, BigDecimal total, BigDecimal totalArea,
            List<HeatingCostCalculator.Share> shares, boolean owner) {
        BigDecimal area = BigDecimal.ZERO;
        BigDecimal units = null;
        BigDecimal m3 = null;
        BigDecimal hc = BigDecimal.ZERO;
        BigDecimal ha = BigDecimal.ZERO;
        BigDecimal wc = BigDecimal.ZERO;
        BigDecimal wa = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal co2 = BigDecimal.ZERO;
        BigDecimal landlord = BigDecimal.ZERO;
        BigDecimal labor = BigDecimal.ZERO;
        Integer percent = null;
        long days = 0;
        for (HeatingCostCalculator.Share s : shares) {
            area = area.add(s.area());
            units = s.heatingUnits() == null ? units : (units == null ? BigDecimal.ZERO : units).add(s.heatingUnits());
            m3 = s.hotWaterM3() == null ? m3 : (m3 == null ? BigDecimal.ZERO : m3).add(s.hotWaterM3());
            hc = hc.add(s.heatingConsumptionCost());
            ha = ha.add(s.heatingAreaCost());
            wc = wc.add(s.hotWaterConsumptionCost());
            wa = wa.add(s.hotWaterAreaCost());
            gross = gross.add(s.gross());
            co2 = co2.add(s.co2Costs());
            landlord = landlord.add(s.landlordShare());
            labor = labor.add(s.laborCost());
            percent = s.co2TenantPercent() != null ? s.co2TenantPercent() : percent;
            days = Math.max(days, PeriodShare.days(s.from(), s.to()));
        }
        BigDecimal amount = owner ? gross : gross.subtract(landlord);
        HeatingDetails details = new HeatingDetails(area, units, m3, scale(hc), scale(ha), scale(wc), scale(wa),
                gross, owner ? BigDecimal.ZERO.setScale(2) : co2, owner ? null : percent,
                owner ? BigDecimal.ZERO.setScale(2) : landlord);
        return new Line(costTypeId, AllocationKey.HEATING_COSTS, null, null, total, totalArea, area, days, amount,
                labor, details);
    }

    /** Consumption of a segment as for the key CONSUMPTION: from the end of the previous segment on. */
    private static Consumption.Result segmentConsumption(Input input, long unitId, String meterType,
            Segment segment) {
        LocalDate start = segment.from().equals(input.periodFrom()) ? input.periodFrom()
                : segment.from().minusDays(1);
        return input.consumption().consumption(unitId, meterType, start, segment.to());
    }

    /** Whether the unit's readings at the period boundaries are themselves estimated (then no interim issue). */
    private static boolean periodEstimated(Input input, long unitId, HeatingInput heating, UnitHeating own) {
        Consumption.Result heat = own.hasHeatingMeter() ? input.consumption().consumption(unitId,
                heating.heatingMeterType(), input.periodFrom(), input.periodTo()) : null;
        Consumption.Result water = own.hasHotWaterMeter() ? input.consumption().consumption(unitId, "HOT_WATER",
                input.periodFrom(), input.periodTo()) : null;
        return (heat != null && heat.estimated()) || (water != null && water.estimated());
    }

    private static BigDecimal value(Consumption.Result result) {
        return result == null || result.missing() ? null : result.value();
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static void distribute(Input input, CostInput cost, List<Segment> segments, Map<Long, LeaseInput> leases,
            List<Warning> warnings, Map<Long, List<Line>> lines, List<Line> ownerLines) {
        List<Segment> participating = segments.stream().filter(s -> participates(s.unit(), cost)).toList();
        if (participating.isEmpty()) {
            warnings.add(new Warning(WarningCode.NO_PARTICIPATING_UNITS, null, null, cost.costTypeId()));
            ownerLines.add(line(cost, cost.amount(), BigDecimal.ZERO, BigDecimal.ZERO, 0, cost.amount(),
                    cost.laborCost()));
            return;
        }
        Map<Long, Long> personsUnitOfLease = personsUnits(participating);
        Map<Long, Share> byLease = new LinkedHashMap<>();
        BigDecimal vacantBasis = BigDecimal.ZERO;
        long vacantDays = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Segment segment : participating) {
            BigDecimal basis = basis(input, cost, segment, leases, personsUnitOfLease, warnings);
            total = total.add(basis);
            if (segment.leaseId() == null) {
                vacantBasis = vacantBasis.add(basis);
                vacantDays += segment.days();
            } else {
                Share previous = byLease.get(segment.leaseId());
                byLease.put(segment.leaseId(), previous == null ? new Share(segment.leaseId(), basis, segment.days())
                        : new Share(segment.leaseId(), previous.basis().add(basis),
                                Math.max(previous.days(), segment.days())));
            }
        }
        if (total.signum() == 0) {
            warnings.add(new Warning(WarningCode.ZERO_BASIS, null, null, cost.costTypeId()));
            ownerLines.add(line(cost, cost.amount(), total, total, 0, cost.amount(), cost.laborCost()));
            return;
        }
        for (Share share : byLease.values()) {
            lines.get(share.leaseId()).add(line(cost, cost.amount(), total, share.basis(), share.days(),
                    part(cost.amount(), share.basis(), total), part(cost.laborCost(), share.basis(), total)));
        }
        if (vacantBasis.signum() != 0) {
            ownerLines.add(line(cost, cost.amount(), total, vacantBasis, vacantDays,
                    part(cost.amount(), vacantBasis, total), part(cost.laborCost(), vacantBasis, total)));
        }
    }

    /**
     * The parts of a mixed key as costs of their own: amount and labour costs by percentage, rounded HALF_UP to cents,
     * the last part takes the remainder so the parts add up to the cost.
     */
    static List<CostInput> parts(CostInput cost) {
        List<CostInput> parts = new ArrayList<>();
        BigDecimal amountLeft = cost.amount();
        BigDecimal laborLeft = cost.laborCost();
        for (int i = 0; i < cost.parts().size(); i++) {
            KeyPart part = cost.parts().get(i);
            boolean last = i == cost.parts().size() - 1;
            BigDecimal amount = last ? amountLeft : percentOf(cost.amount(), part.percent());
            BigDecimal labor = cost.laborCost() == null ? null
                    : last ? laborLeft : percentOf(cost.laborCost(), part.percent());
            amountLeft = amountLeft.subtract(amount);
            laborLeft = laborLeft == null ? null : laborLeft.subtract(labor);
            // The part's cost keeps its own part, so its lines carry the percentage.
            parts.add(new CostInput(cost.costTypeId(), part.key(), cost.scope(), cost.selectedUnitIds(),
                    part.meterType(), cost.buildingId(), cost.unitId(), amount, labor, List.of(part)));
        }
        return parts;
    }

    private static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** Lines of the metering service: amounts as entered, per lease and for the owner's vacancy (decision 41). */
    private static void direct(Input input, Map<Long, List<Line>> lines, List<Line> ownerLines) {
        Map<Long, List<ExternalShareInput>> byCostType = new TreeMap<>();
        input.externalShares().forEach(s -> byCostType.computeIfAbsent(s.costTypeId(), k -> new ArrayList<>()).add(s));
        byCostType.forEach((costTypeId, shares) -> {
            BigDecimal total = shares.stream().map(ExternalShareInput::amount).reduce(BigDecimal.ZERO,
                    BigDecimal::add);
            Map<Long, List<ExternalShareInput>> byOccupant = new LinkedHashMap<>();
            shares.forEach(s -> byOccupant.computeIfAbsent(s.leaseId(), k -> new ArrayList<>()).add(s));
            byOccupant.forEach((leaseId, own) -> {
                BigDecimal amount = own.stream().map(ExternalShareInput::amount).reduce(BigDecimal.ZERO,
                        BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
                BigDecimal labor = own.stream().map(s -> s.laborCost() == null ? BigDecimal.ZERO : s.laborCost())
                        .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
                Line line = new Line(costTypeId, AllocationKey.DIRECT, null, null, total, total, amount, 0, amount,
                        labor);
                List<Line> target = leaseId == null ? ownerLines : lines.get(leaseId);
                (target == null ? ownerLines : target).add(line);
            });
        });
    }

    /** The basis of a segment for the key of the cost. */
    private static BigDecimal basis(Input input, CostInput cost, Segment segment, Map<Long, LeaseInput> leases,
            Map<Long, Long> personsUnitOfLease, List<Warning> warnings) {
        UnitInput unit = segment.unit();
        long days = segment.days();
        return switch (cost.key()) {
            case AREA -> {
                if (unit.area() == null) {
                    warnings.add(new Warning(WarningCode.MISSING_AREA, unit.id(), null, cost.costTypeId()));
                    yield BigDecimal.ZERO;
                }
                yield unit.area().multiply(BigDecimal.valueOf(days));
            }
            case UNITS -> BigDecimal.valueOf(days);
            case PERSONS -> persons(segment, leases, personsUnitOfLease, warnings, cost.costTypeId());
            case CO_OWNERSHIP_SHARE -> coOwnership(segment, warnings, cost.costTypeId());
            case CONSUMPTION -> consumption(input, cost, segment, warnings);
            case DIRECT, HEATING_COSTS, MIXED -> BigDecimal.ZERO;
        };
    }

    /** Person-days; a vacant unit counts as one person (decision 40); a lease counts once, on one of its units. */
    private static BigDecimal persons(Segment segment, Map<Long, LeaseInput> leases, Map<Long, Long> personsUnits,
            List<Warning> warnings, long costTypeId) {
        if (segment.leaseId() == null) {
            return BigDecimal.valueOf(segment.days());
        }
        if (!Objects.equals(personsUnits.get(segment.leaseId()), segment.unit().id())) {
            return BigDecimal.ZERO;
        }
        LeaseInput lease = leases.get(segment.leaseId());
        long personDays = 0;
        for (LocalDate day = segment.from(); !day.isAfter(segment.to()); day = day.plusDays(1)) {
            LocalDate current = day;
            PersonsFrom persons = lease.persons().stream().filter(p -> !p.from().isAfter(current))
                    .reduce((first, second) -> second).orElse(null);
            if (persons == null) {
                warnings.add(new Warning(WarningCode.MISSING_PERSONS, segment.unit().id(), lease.leaseId(),
                        costTypeId));
                personDays += 1;
            } else {
                personDays += persons.persons();
            }
        }
        return BigDecimal.valueOf(personDays);
    }

    private static BigDecimal coOwnership(Segment segment, List<Warning> warnings, long costTypeId) {
        BigDecimal sum = BigDecimal.ZERO;
        for (LocalDate day = segment.from(); !day.isAfter(segment.to()); day = day.plusDays(1)) {
            LocalDate current = day;
            BigDecimal value = segment.unit().coOwnershipShares().stream().filter(v -> v.covers(current))
                    .map(DatedValue::value).findFirst().orElse(null);
            if (value == null) {
                warnings.add(new Warning(WarningCode.MISSING_CO_OWNERSHIP_SHARE, segment.unit().id(), null,
                        costTypeId));
            } else {
                sum = sum.add(value);
            }
        }
        return sum;
    }

    /**
     * Consumption from the end of the previous segment (or the period start) to the end of this one, so consecutive
     * segments add up to the consumption of the period.
     */
    private static BigDecimal consumption(Input input, CostInput cost, Segment segment, List<Warning> warnings) {
        LocalDate start = segment.from().equals(input.periodFrom()) ? input.periodFrom()
                : segment.from().minusDays(1);
        Consumption.Result result = input.consumption().consumption(segment.unit().id(), cost.meterType(), start,
                segment.to());
        if (result.missing()) {
            warnings.add(new Warning(WarningCode.MISSING_CONSUMPTION, segment.unit().id(), segment.leaseId(),
                    cost.costTypeId()));
            return BigDecimal.ZERO;
        }
        boolean onlyMissing = readingGaps(input, segment.unit().id(), result, warnings);
        if (result.estimated() && !onlyMissing) {
            warnings.add(new Warning(WarningCode.ESTIMATED_CONSUMPTION, segment.unit().id(), segment.leaseId(),
                    cost.costTypeId()));
        }
        return result.value();
    }

    /**
     * Adds an error {@code READING_MISSING} per meter and date whose nearest real reading is more than 7 days away
     * (requirement 213); the value stays interpolated by days. True if every estimated value was such a missing
     * reading, so no warning {@code ESTIMATED_CONSUMPTION} is needed beside the errors.
     */
    private static boolean readingGaps(Input input, long unitId, Consumption.Result result, List<Warning> warnings) {
        if (result == null || result.gaps().isEmpty()) {
            return false;
        }
        boolean onlyMissing = true;
        for (Consumption.Gap gap : result.gaps()) {
            if (!gap.missing()) {
                onlyMissing = false;
                continue;
            }
            Map<String, String> params = new LinkedHashMap<>();
            if (gap.meterId() != null) {
                params.put("meterId", String.valueOf(gap.meterId()));
            }
            params.put("meter", Objects.toString(gap.meterNumber(), ""));
            params.put("date", gap.date().toString());
            params.put("kind", readingKind(input, gap).name());
            warnings.add(new Warning(WarningCode.READING_MISSING, unitId, null, null, params));
        }
        return onlyMissing;
    }

    private static ReadingKind readingKind(Input input, Consumption.Gap gap) {
        return switch (gap.boundary()) {
            case INSTALLATION -> ReadingKind.INSTALLATION;
            case REMOVAL -> ReadingKind.REMOVAL;
            case FROM -> gap.date().equals(input.periodFrom()) ? ReadingKind.START : ReadingKind.CHANGE;
            case TO -> gap.date().equals(input.periodTo()) ? ReadingKind.END : ReadingKind.CHANGE;
        };
    }

    /** Units of the bill scope that the rule lets take part (decision 37). */
    private static boolean participates(UnitInput unit, CostInput cost) {
        if (cost.unitId() != null) {
            return unit.id() == cost.unitId();
        }
        if (cost.buildingId() != null && unit.buildingId() != cost.buildingId()) {
            return false;
        }
        return switch (cost.scope()) {
            case ALL -> unit.kind() != UnitKind.OTHER;
            case RESIDENTIAL -> unit.kind() == UnitKind.RESIDENTIAL;
            case COMMERCIAL -> unit.kind() == UnitKind.COMMERCIAL;
            case SELECTED -> cost.selectedUnitIds().contains(unit.id());
        };
    }

    /** For the persons key: the participating unit with the lowest ID of each lease. */
    private static Map<Long, Long> personsUnits(List<Segment> participating) {
        Map<Long, Long> units = new LinkedHashMap<>();
        participating.stream().filter(s -> s.leaseId() != null)
                .forEach(s -> units.merge(s.leaseId(), s.unit().id(), Math::min));
        return units;
    }

    /** Occupied and vacant segments of every unit within the period. */
    private static List<Segment> segments(Input input) {
        List<Segment> segments = new ArrayList<>();
        for (UnitInput unit : input.units()) {
            List<LeaseInput> occupants = input.leases().stream().filter(l -> l.unitIds().contains(unit.id()))
                    .sorted(Comparator.comparing(LeaseInput::from)).toList();
            LocalDate next = input.periodFrom();
            for (LeaseInput lease : occupants) {
                LocalDate from = latest(lease.from(), input.periodFrom());
                LocalDate to = earliest(lease.to(), input.periodTo());
                if (from.isAfter(to)) {
                    continue;
                }
                if (from.isAfter(next)) {
                    segments.add(new Segment(unit, null, next, from.minusDays(1)));
                }
                segments.add(new Segment(unit, lease.leaseId(), latest(from, next), to));
                next = to.plusDays(1);
            }
            if (!next.isAfter(input.periodTo())) {
                segments.add(new Segment(unit, null, next, input.periodTo()));
            }
        }
        return segments;
    }

    /** A line of the cost; a part of a mixed key (its single part) carries the percentage. */
    private static Line line(CostInput cost, BigDecimal totalAmount, BigDecimal totalBasis, BigDecimal basis,
            long days, BigDecimal amount, BigDecimal laborCost) {
        BigDecimal percent = cost.key() != AllocationKey.MIXED && cost.parts().size() == 1
                ? cost.parts().getFirst().percent() : null;
        return new Line(cost.costTypeId(), cost.key(), cost.buildingId(), cost.unitId(),
                totalAmount.setScale(2, RoundingMode.HALF_UP), totalBasis, basis, days,
                amount.setScale(2, RoundingMode.HALF_UP),
                laborCost == null ? BigDecimal.ZERO.setScale(2) : laborCost.setScale(2, RoundingMode.HALF_UP), null,
                percent);
    }

    /** {@code amount × basis ÷ total}, rounded HALF_UP to cents (decision 46). */
    private static BigDecimal part(BigDecimal amount, BigDecimal basis, BigDecimal total) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return amount.multiply(basis, PRECISION).divide(total, PRECISION).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(List<Line> lines, java.util.function.Function<Line, BigDecimal> field) {
        return lines.stream().map(field).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        if (a == null) {
            return b;
        }
        return a.isBefore(b) ? a : b;
    }
}
