package org.opentenancy.reports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.opentenancy.accounting.MissingRent;
import org.opentenancy.accounting.MissingRent.AgeBand;
import org.opentenancy.accounting.MissingRent.MissingCharge;
import org.opentenancy.accounting.StatementPositionService;
import org.opentenancy.accounting.StatementPositionService.Placement;
import org.opentenancy.finance.LoanQuery;
import org.opentenancy.reports.Letting.LeaseSpan;
import org.opentenancy.reports.Letting.Tenure;
import org.opentenancy.reports.Letting.TurnoverYear;
import org.opentenancy.reports.Letting.UnitInfo;
import org.opentenancy.reports.Letting.VacancyMonth;
import org.opentenancy.reports.ReportRepository.BillRow;
import org.opentenancy.reports.ReportRepository.LeaseLabel;
import org.opentenancy.reports.ReportRepository.RentCharge;
import org.opentenancy.reports.ReportRepository.RentLine;
import org.opentenancy.reports.ReportRepository.ScopeUnit;
import org.opentenancy.reports.ReportRepository.StatementRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The reports of requirement 068, computed on request (ADR-035). */
@Service
@Transactional(readOnly = true)
class ReportService {

    /** Statements more than this share above the property average per m² are highlighted (requirement 068). */
    private static final BigDecimal HIGHLIGHT = new BigDecimal("1.30");
    private static final Set<String> OPERATING = Set.of("OPERATING", "HEATING");
    /** Expense keys of the finance report next to the expense groups (requirement 070). */
    static final String LOAN_INTEREST = "LOAN_INTEREST";
    static final String LOAN_REPAYMENT = "LOAN_REPAYMENT";

    private final ReportRepository repository;
    private final MissingRent missingRent;
    private final LoanQuery loans;
    private final StatementPositionService positions;
    private final Clock clock;

    ReportService(ReportRepository repository, MissingRent missingRent, LoanQuery loans,
            StatementPositionService positions, Clock clock) {
        this.repository = repository;
        this.positions = positions;
        this.missingRent = missingRent;
        this.loans = loans;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Property, owner and period of a report; the period is complete (defaults applied). */
    record Filter(Long propertyId, Long ownerId, YearMonth from, YearMonth to) {

        LocalDate firstDay() {
            return from.atDay(1);
        }

        LocalDate lastDay() {
            return to.atEndOfMonth();
        }
    }

    /** The scope of a report: units (all types), the apartments and commercial units, their leases. */
    private record Scope(List<ScopeUnit> units, List<UnitInfo> rented, List<LeaseSpan> leases,
            Set<Long> propertyIds) {

        Set<Long> unitIds() {
            return units.stream().map(ScopeUnit::id).collect(Collectors.toSet());
        }

        Set<Long> leaseIds() {
            return leases.stream().map(LeaseSpan::leaseId).collect(Collectors.toSet());
        }
    }

    private Scope scope(Filter filter) {
        List<ScopeUnit> units = repository.units(filter.propertyId(), filter.ownerId(), filter.firstDay(),
                filter.lastDay());
        List<UnitInfo> rented = units.stream().filter(u -> ReportRepository.RENTED_SPACE.contains(u.type()))
                .map(ScopeUnit::info).toList();
        List<LeaseSpan> leases = repository.leases(units.stream().map(ScopeUnit::id).toList(), today());
        Set<Long> properties = new java.util.LinkedHashSet<>(repository.propertyIds(filter.propertyId(),
                filter.ownerId(), filter.firstDay(), filter.lastDay()));
        units.forEach(u -> properties.add(u.propertyId()));
        return new Scope(units, rented, leases, properties);
    }

    // Letting

    record PropertyVacancy(long propertyId, String propertyName, List<VacancyMonth> months) {
    }

    record VacancyReport(List<VacancyMonth> months, List<PropertyVacancy> properties) {
    }

    VacancyReport vacancy(Filter filter) {
        Scope scope = scope(filter);
        List<VacancyMonth> months = Letting.vacancy(scope.rented(), scope.leases(), filter.from(), filter.to(),
                today());
        List<PropertyVacancy> properties = byProperty(scope.rented()).entrySet().stream()
                .map(e -> new PropertyVacancy(e.getKey(), e.getValue().getFirst().propertyName(),
                        Letting.vacancy(e.getValue(), scope.leases(), filter.from(), filter.to(), today())))
                .toList();
        return new VacancyReport(months, properties);
    }

    record PropertyTurnover(long propertyId, String propertyName, List<TurnoverYear> years, Tenure tenure) {
    }

    record TurnoverReport(List<TurnoverYear> years, Tenure tenure, List<PropertyTurnover> properties) {
    }

    TurnoverReport turnover(Filter filter) {
        Scope scope = scope(filter);
        int fromYear = filter.from().getYear();
        int toYear = filter.to().getYear();
        List<PropertyTurnover> properties = byProperty(scope.rented()).entrySet().stream()
                .map(e -> {
                    Set<Long> ids = e.getValue().stream().map(UnitInfo::id).collect(Collectors.toSet());
                    List<LeaseSpan> leases = scope.leases().stream()
                            .filter(l -> l.unitIds().stream().anyMatch(ids::contains)).toList();
                    return new PropertyTurnover(e.getKey(), e.getValue().getFirst().propertyName(),
                            Letting.turnover(e.getValue(), leases, fromYear, toYear, today()),
                            Letting.tenure(leases, today()));
                }).toList();
        List<LeaseSpan> rentedLeases = leasesOf(scope.leases(), scope.rented());
        return new TurnoverReport(Letting.turnover(scope.rented(), rentedLeases, fromYear, toYear, today()),
                Letting.tenure(rentedLeases, today()), properties);
    }

    // Rents and arrears

    /** A line of the rent roll: a lease with its units, or a vacant unit. */
    record RentRollRow(Long leaseId, String reference, List<String> tenantNames, long propertyId,
            String propertyName, List<String> unitNames, BigDecimal area, BigDecimal baseRent,
            BigDecimal utilityPrepayment, BigDecimal heatingPrepayment, BigDecimal otherRent, BigDecimal total,
            BigDecimal baseRentPerSqm, LocalDate lastRentChange, boolean vacant) {

        @Override
        public String toString() {
            return "RentRollRow[leaseId=" + leaseId + ", redacted]";
        }
    }

    List<RentRollRow> rentRoll(Filter filter) {
        Scope scope = scope(filter);
        LocalDate day = today();
        Map<Long, ScopeUnit> units = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::id, u -> u, (a, b) -> a, LinkedHashMap::new));
        List<LeaseSpan> current = scope.leases().stream().filter(l -> l.covers(day)).toList();
        Set<Long> leaseIds = current.stream().map(LeaseSpan::leaseId).collect(Collectors.toSet());
        Map<Long, List<RentLine>> rents = repository.currentRent(leaseIds, day);
        Map<Long, LocalDate> changes = repository.lastRentChange(leaseIds, day);
        Map<Long, LeaseLabel> labels = repository.labels(leaseIds, day);
        List<RentRollRow> rows = new ArrayList<>();
        Set<Long> let = new java.util.HashSet<>();
        for (LeaseSpan lease : current) {
            List<ScopeUnit> leased = lease.unitIds().stream().map(units::get).filter(Objects::nonNull).toList();
            if (leased.isEmpty()) {
                continue;
            }
            leased.forEach(u -> let.add(u.id()));
            List<RentLine> lines = rents.getOrDefault(lease.leaseId(), List.of());
            BigDecimal base = sum(lines, "BASE_RENT");
            BigDecimal utility = sum(lines, "UTILITY_PREPAYMENT");
            BigDecimal heating = sum(lines, "HEATING_PREPAYMENT");
            BigDecimal total = lines.stream().map(RentLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal area = leased.stream().filter(u -> ReportRepository.RENTED_SPACE.contains(u.type())
                    && u.area() != null).map(ScopeUnit::area).reduce(BigDecimal.ZERO, BigDecimal::add);
            LeaseLabel label = labels.get(lease.leaseId());
            rows.add(new RentRollRow(lease.leaseId(), label == null ? null : label.reference(),
                    label == null ? List.of() : label.tenantNames(), leased.getFirst().propertyId(),
                    leased.getFirst().propertyName(), leased.stream().map(ScopeUnit::name).toList(),
                    area.signum() == 0 ? null : area, base, utility, heating,
                    total.subtract(base).subtract(utility).subtract(heating), total,
                    area.signum() == 0 ? null : base.divide(area, 2, RoundingMode.HALF_UP),
                    changes.get(lease.leaseId()), false));
        }
        units.values().stream().filter(u -> !let.contains(u.id())
                        && ReportRepository.RENTED_SPACE.contains(u.type()))
                .forEach(u -> rows.add(new RentRollRow(null, null, List.of(), u.propertyId(), u.propertyName(),
                        List.of(u.name()), u.area(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, null, null, true)));
        rows.sort(Comparator.comparing(RentRollRow::propertyName).thenComparing(r -> r.unitNames().getFirst()));
        return rows;
    }

    private static BigDecimal sum(List<RentLine> lines, String type) {
        return lines.stream().filter(l -> type.equals(l.type())).map(RentLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Expected and received rent of a month (decision 231). */
    record ReceivedMonth(YearMonth month, BigDecimal expected, BigDecimal inTime, BigDecimal late,
            BigDecimal missing, BigDecimal notYetDue) {
    }

    enum CellStatus {
        PAID,
        PAID_LATE,
        PARTLY_PAID,
        MISSING,
        NOT_YET_DUE,
        NONE
    }

    record ReceivedCell(YearMonth month, CellStatus status, BigDecimal expected, BigDecimal paid) {
    }

    record ReceivedLease(long leaseId, String reference, List<String> tenantNames, String propertyName,
            List<ReceivedCell> months) {

        @Override
        public String toString() {
            return "ReceivedLease[leaseId=" + leaseId + ", redacted]";
        }
    }

    record ReceivedReport(int missingAfterDays, List<ReceivedMonth> months, List<ReceivedLease> leases) {
    }

    ReceivedReport received(Filter filter) {
        Scope scope = scope(filter);
        LocalDate today = today();
        int days = missingRent.afterDays();
        List<RentCharge> charges = repository.rentCharges(scope.leaseIds(), filter.firstDay(), filter.lastDay());
        Map<YearMonth, BigDecimal[]> months = new TreeMap<>();
        Map<Long, Map<YearMonth, BigDecimal[]>> cells = new HashMap<>();
        for (RentCharge charge : charges) {
            BigDecimal inTime = charge.paid().stream()
                    .filter(p -> !p.bookingDate().isAfter(charge.dueDate().plusDays(days)))
                    .map(ReportRepository.Paid::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal paid = charge.paidAmount();
            BigDecimal open = charge.amount().subtract(paid).max(BigDecimal.ZERO);
            boolean missing = open.signum() > 0 && MissingRent.isMissing(charge.dueDate(), today, days);
            YearMonth month = YearMonth.from(charge.dueDate());
            BigDecimal[] values = months.computeIfAbsent(month, m -> zeros(5));
            add(values, charge.amount(), inTime, paid.subtract(inTime), missing ? open : BigDecimal.ZERO,
                    missing ? BigDecimal.ZERO : open);
            add(cells.computeIfAbsent(charge.leaseId(), k -> new TreeMap<>()).computeIfAbsent(month, m -> zeros(5)),
                    charge.amount(), inTime, paid.subtract(inTime), missing ? open : BigDecimal.ZERO,
                    missing ? BigDecimal.ZERO : open);
        }
        List<ReceivedMonth> series = new ArrayList<>();
        for (YearMonth m = filter.from(); !m.isAfter(filter.to()) && !m.atDay(1).isAfter(today); m = m.plusMonths(1)) {
            BigDecimal[] v = months.getOrDefault(m, zeros(5));
            series.add(new ReceivedMonth(m, v[0], v[1], v[2], v[3], v[4]));
        }
        Map<Long, LeaseLabel> labels = repository.labels(cells.keySet(), today);
        Map<Long, String> propertyOfLease = new HashMap<>();
        Map<Long, String> propertyNames = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::id, ScopeUnit::propertyName, (a, b) -> a));
        scope.leases().forEach(l -> propertyOfLease.put(l.leaseId(), propertyNames.get(l.unitIds().getFirst())));
        List<ReceivedLease> leases = cells.entrySet().stream().map(e -> {
            LeaseLabel label = labels.get(e.getKey());
            List<ReceivedCell> row = series.stream().map(m -> cell(m.month(), e.getValue().get(m.month())))
                    .toList();
            return new ReceivedLease(e.getKey(), label == null ? null : label.reference(),
                    label == null ? List.of() : label.tenantNames(), propertyOfLease.get(e.getKey()), row);
        }).sorted(Comparator.comparing((ReceivedLease l) -> Objects.toString(l.propertyName(), ""))
                .thenComparing(l -> Objects.toString(l.reference(), ""))).toList();
        return new ReceivedReport(days, series, leases);
    }

    private static ReceivedCell cell(YearMonth month, BigDecimal[] v) {
        if (v == null || v[0].signum() == 0) {
            return new ReceivedCell(month, CellStatus.NONE, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal paid = v[1].add(v[2]);
        CellStatus status;
        if (v[3].signum() == 0 && v[4].signum() == 0) {
            status = v[2].signum() > 0 ? CellStatus.PAID_LATE : CellStatus.PAID;
        } else if (v[3].signum() > 0) {
            status = paid.signum() > 0 ? CellStatus.PARTLY_PAID : CellStatus.MISSING;
        } else {
            status = paid.signum() > 0 ? CellStatus.PARTLY_PAID : CellStatus.NOT_YET_DUE;
        }
        return new ReceivedCell(month, status, v[0], paid);
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] values = new BigDecimal[n];
        java.util.Arrays.fill(values, BigDecimal.ZERO);
        return values;
    }

    private static void add(BigDecimal[] values, BigDecimal... amounts) {
        for (int i = 0; i < amounts.length; i++) {
            values[i] = values[i].add(amounts[i]);
        }
    }

    record ArrearsLease(long leaseId, String reference, List<String> tenantNames, String propertyName,
            BigDecimal total, LocalDate oldestDueDate, long daysOverdue, AgeBand ageBand) {

        @Override
        public String toString() {
            return "ArrearsLease[leaseId=" + leaseId + ", redacted]";
        }
    }

    record ArrearsBand(AgeBand band, BigDecimal amount, int leases) {
    }

    record ArrearsReport(BigDecimal total, List<ArrearsBand> bands, List<ArrearsLease> leases) {
    }

    ArrearsReport arrears(Filter filter) {
        Scope scope = scope(filter);
        Map<Long, List<MissingCharge>> missing = missingRent.ofLeases(scope.leaseIds());
        Map<Long, LeaseLabel> labels = repository.labels(missing.keySet(), today());
        Map<Long, String> propertyNames = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::id, ScopeUnit::propertyName, (a, b) -> a));
        Map<Long, String> propertyOfLease = new HashMap<>();
        scope.leases().forEach(l -> propertyOfLease.put(l.leaseId(), propertyNames.get(l.unitIds().getFirst())));
        List<ArrearsLease> leases = missing.entrySet().stream().map(e -> {
            MissingCharge oldest = e.getValue().getFirst();
            BigDecimal total = e.getValue().stream().map(MissingCharge::open).reduce(BigDecimal.ZERO,
                    BigDecimal::add);
            LeaseLabel label = labels.get(e.getKey());
            return new ArrearsLease(e.getKey(), label == null ? null : label.reference(),
                    label == null ? List.of() : label.tenantNames(), propertyOfLease.get(e.getKey()), total,
                    oldest.dueDate(), oldest.daysOverdue(), AgeBand.of(oldest.daysOverdue()));
        }).sorted(Comparator.comparing(ArrearsLease::total).reversed()).toList();
        // Bands by the age of each missing charge, so that one lease can appear in several bands.
        Map<AgeBand, BigDecimal> amounts = new LinkedHashMap<>();
        Map<AgeBand, Set<Long>> leasesPerBand = new LinkedHashMap<>();
        for (AgeBand band : AgeBand.values()) {
            amounts.put(band, BigDecimal.ZERO);
            leasesPerBand.put(band, new java.util.HashSet<>());
        }
        missing.forEach((lease, charges) -> charges.forEach(c -> {
            AgeBand band = AgeBand.of(c.daysOverdue());
            amounts.merge(band, c.open(), BigDecimal::add);
            leasesPerBand.get(band).add(lease);
        }));
        return new ArrearsReport(leases.stream().map(ArrearsLease::total).reduce(BigDecimal.ZERO, BigDecimal::add),
                amounts.entrySet().stream().map(e -> new ArrearsBand(e.getKey(), e.getValue(),
                        leasesPerBand.get(e.getKey()).size())).toList(), leases);
    }

    // Costs

    /**
     * Amounts per year of one statement position (requirement 074): its cost types summed, named in German
     * ({@code name}) and English; {@code costTypeId} is its first cost type.
     */
    record CostSeries(long costTypeId, String name, String nameEn, String expenseGroup,
            Map<Integer, BigDecimal> years) {
    }

    /** {@code perSqmMonth} per year: the total divided by the rented area and 12 months. */
    record CostReport(List<Integer> years, BigDecimal area, List<CostSeries> costTypes, Map<Integer, BigDecimal> totals,
            Map<Integer, BigDecimal> perSqmMonth) {
    }

    CostReport operatingCosts(Filter filter) {
        Scope scope = scope(filter);
        List<BillRow> bills = repository.bills(scope.propertyIds(), scope.unitIds(), filter.firstDay(),
                filter.lastDay()).stream().filter(b -> OPERATING.contains(b.expenseGroup())).toList();
        Map<Long, Placement> placements = filter.propertyId() != null ? positions.placements(filter.propertyId())
                : positions.defaultPlacements();
        return costReport(bills, years(filter), rentedArea(scope), placements);
    }

    private static CostReport costReport(List<BillRow> bills, List<Integer> years, BigDecimal area,
            Map<Long, Placement> placements) {
        Map<String, CostSeries> series = new LinkedHashMap<>();
        Map<Integer, BigDecimal> totals = new TreeMap<>();
        years.forEach(y -> totals.put(y, BigDecimal.ZERO));
        for (BillRow bill : bills) {
            Placement position = placements.get(bill.costTypeId());
            String key = position == null ? "c" + bill.costTypeId() : "p" + position.order();
            CostSeries s = series.computeIfAbsent(key, k -> new CostSeries(bill.costTypeId(),
                    position == null ? bill.costTypeName() : position.nameDe(),
                    position == null ? bill.costTypeName() : position.nameEn(), bill.expenseGroup(), new TreeMap<>()));
            YearSplit.split(bill.grossAmount(), bill.servicePeriodFrom(), bill.servicePeriodTo(), bill.invoiceDate())
                    .forEach((year, amount) -> {
                        if (totals.containsKey(year)) {
                            s.years().merge(year, amount, BigDecimal::add);
                            totals.merge(year, amount, BigDecimal::add);
                        }
                    });
        }
        Map<Integer, BigDecimal> perSqm = new TreeMap<>();
        totals.forEach((year, total) -> perSqm.put(year, area.signum() == 0 ? null
                : total.divide(area.multiply(BigDecimal.valueOf(12)), 2, RoundingMode.HALF_UP)));
        List<CostSeries> sorted = series.values().stream().filter(s -> !s.years().isEmpty())
                .sorted(Comparator.comparing(CostSeries::name)).toList();
        return new CostReport(years, area, sorted, totals, perSqm);
    }

    record HeatingYear(int year, BigDecimal costs, BigDecimal energyKwh, BigDecimal perSqm) {
    }

    record HeatingReport(BigDecimal area, List<HeatingYear> years) {
    }

    HeatingReport heating(Filter filter) {
        Scope scope = scope(filter);
        BigDecimal area = rentedArea(scope);
        Map<Integer, BigDecimal> costs = new TreeMap<>();
        Map<Integer, BigDecimal> energy = new TreeMap<>();
        List<Integer> years = years(filter);
        years.forEach(y -> {
            costs.put(y, BigDecimal.ZERO);
            energy.put(y, BigDecimal.ZERO);
        });
        for (BillRow bill : repository.bills(scope.propertyIds(), scope.unitIds(), filter.firstDay(),
                filter.lastDay())) {
            if (!"HEATING".equals(bill.expenseGroup())) {
                continue;
            }
            Map<Integer, BigDecimal> parts = YearSplit.split(bill.grossAmount(), bill.servicePeriodFrom(),
                    bill.servicePeriodTo(), bill.invoiceDate());
            parts.forEach((year, amount) -> {
                if (costs.containsKey(year)) {
                    costs.merge(year, amount, BigDecimal::add);
                    if (bill.energyKwh() != null && bill.grossAmount().signum() > 0) {
                        energy.merge(year, bill.energyKwh().multiply(amount)
                                .divide(bill.grossAmount(), 0, RoundingMode.HALF_UP), BigDecimal::add);
                    }
                }
            });
        }
        return new HeatingReport(area, years.stream().map(y -> new HeatingYear(y, costs.get(y), energy.get(y),
                area.signum() == 0 ? null : costs.get(y).divide(area, 2, RoundingMode.HALF_UP))).toList());
    }

    record RepairBill(long billId, LocalDate invoiceDate, String propertyName, String vendorName, String description,
            BigDecimal amount, Long ticketId) {

        @Override
        public String toString() {
            return "RepairBill[billId=" + billId + ", redacted]";
        }
    }

    record PropertyCosts(long propertyId, String propertyName, Map<Integer, BigDecimal> years) {
    }

    record RepairReport(List<Integer> years, Map<Integer, BigDecimal> totals, List<PropertyCosts> properties,
            List<RepairBill> largest) {
    }

    RepairReport repairs(Filter filter) {
        Scope scope = scope(filter);
        List<Integer> years = years(filter);
        Map<Long, String> names = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::propertyId, ScopeUnit::propertyName, (a, b) -> a));
        List<BillRow> bills = repository.bills(scope.propertyIds(), scope.unitIds(), filter.firstDay(),
                filter.lastDay()).stream().filter(b -> "MAINTENANCE".equals(b.expenseGroup())).toList();
        Map<Integer, BigDecimal> totals = new TreeMap<>();
        years.forEach(y -> totals.put(y, BigDecimal.ZERO));
        Map<Long, Map<Integer, BigDecimal>> perProperty = new LinkedHashMap<>();
        for (BillRow bill : bills) {
            YearSplit.split(bill.grossAmount(), bill.servicePeriodFrom(), bill.servicePeriodTo(), bill.invoiceDate())
                    .forEach((year, amount) -> {
                        if (totals.containsKey(year)) {
                            totals.merge(year, amount, BigDecimal::add);
                            perProperty.computeIfAbsent(bill.propertyId(), k -> new TreeMap<>())
                                    .merge(year, amount, BigDecimal::add);
                        }
                    });
        }
        List<RepairBill> largest = bills.stream()
                .filter(b -> !b.invoiceDate().isBefore(filter.firstDay()) && !b.invoiceDate().isAfter(filter.lastDay()))
                .sorted(Comparator.comparing(BillRow::grossAmount).reversed()).limit(10)
                .map(b -> new RepairBill(b.id(), b.invoiceDate(), names.computeIfAbsent(b.propertyId(), repository::propertyName), b.vendorName(),
                        b.description(), b.grossAmount(), b.ticketId())).toList();
        return new RepairReport(years, totals, perProperty.entrySet().stream()
                .map(e -> new PropertyCosts(e.getKey(), names.computeIfAbsent(e.getKey(), repository::propertyName), e.getValue())).toList(), largest);
    }

    /** Costs of a let unit in a year from final statements; {@code perSqmMonth} as in decision 227. */
    record UnitCosts(long unitId, String unitName, long propertyId, String propertyName, int year,
            BigDecimal costs, BigDecimal area, BigDecimal perSqmMonth, boolean aboveAverage) {
    }

    record PerUnitReport(List<UnitCosts> units, Map<String, BigDecimal> propertyAverages) {
    }

    PerUnitReport costsPerUnit(Filter filter) {
        Scope scope = scope(filter);
        Map<Long, ScopeUnit> units = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::id, u -> u, (a, b) -> a));
        List<StatementRow> statements = repository.finalStatements(scope.propertyIds(), filter.from().getYear(),
                filter.to().getYear());
        // Costs and area-months per unit and year; a lease over several units is split by area.
        record Key(long unitId, int year) {
        }
        Map<Key, BigDecimal[]> values = new LinkedHashMap<>();
        for (StatementRow s : statements) {
            List<ScopeUnit> of = s.unitIds().stream().map(units::get).filter(Objects::nonNull)
                    .filter(u -> u.area() != null && u.area().signum() > 0).toList();
            BigDecimal area = of.stream().map(ScopeUnit::area).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal months = BigDecimal.valueOf(ChronoUnit.DAYS.between(s.periodFrom(), s.periodTo()) + 1)
                    .multiply(BigDecimal.valueOf(12)).divide(BigDecimal.valueOf(365), 6, RoundingMode.HALF_UP);
            for (ScopeUnit unit : of) {
                BigDecimal share = s.totalCosts().multiply(unit.area()).divide(area, 2, RoundingMode.HALF_UP);
                BigDecimal[] v = values.computeIfAbsent(new Key(unit.id(), s.periodTo().getYear()), k -> zeros(2));
                v[0] = v[0].add(share);
                v[1] = v[1].add(unit.area().multiply(months));
            }
        }
        Map<String, BigDecimal[]> averages = new HashMap<>();
        values.forEach((key, v) -> {
            BigDecimal[] a = averages.computeIfAbsent(units.get(key.unitId()).propertyId() + "/" + key.year(),
                    k -> zeros(2));
            a[0] = a[0].add(v[0]);
            a[1] = a[1].add(v[1]);
        });
        Map<String, BigDecimal> averagePerSqm = new TreeMap<>();
        averages.forEach((k, a) -> averagePerSqm.put(k, a[1].signum() == 0 ? BigDecimal.ZERO
                : a[0].divide(a[1], 2, RoundingMode.HALF_UP)));
        List<UnitCosts> result = values.entrySet().stream().map(e -> {
            ScopeUnit unit = units.get(e.getKey().unitId());
            BigDecimal perSqm = e.getValue()[0].divide(e.getValue()[1], 2, RoundingMode.HALF_UP);
            BigDecimal average = averagePerSqm.get(unit.propertyId() + "/" + e.getKey().year());
            return new UnitCosts(unit.id(), unit.name(), unit.propertyId(), unit.propertyName(), e.getKey().year(),
                    e.getValue()[0], unit.area(), perSqm,
                    average.signum() > 0 && perSqm.compareTo(average.multiply(HIGHLIGHT)) > 0);
        }).sorted(Comparator.comparing(UnitCosts::propertyName).thenComparing(UnitCosts::unitName)
                .thenComparing(UnitCosts::year)).toList();
        return new PerUnitReport(result, averagePerSqm);
    }

    // Finances

    /** Income and expenses of a month by payment date (decision 225). */
    record FinanceMonth(YearMonth month, BigDecimal baseRent, BigDecimal prepayments, BigDecimal statementBalances,
            BigDecimal otherIncome, Map<String, BigDecimal> expenses, BigDecimal income, BigDecimal expenseTotal,
            BigDecimal result) {
    }

    record OpenBill(long billId, LocalDate invoiceDate, String propertyName, String costTypeName, String vendorName,
            BigDecimal amount) {

        @Override
        public String toString() {
            return "OpenBill[billId=" + billId + ", redacted]";
        }
    }

    record FinanceReport(List<FinanceMonth> months, List<OpenBill> openBills) {
    }

    FinanceReport finances(Filter filter) {
        Scope scope = scope(filter);
        Map<YearMonth, BigDecimal[]> income = new TreeMap<>();
        for (ReportRepository.Income i : repository.income(scope.leaseIds(), filter.firstDay(), filter.lastDay())) {
            BigDecimal[] v = income.computeIfAbsent(YearMonth.from(i.bookingDate()), m -> zeros(4));
            int slot = switch (i.chargeType()) {
                case "RENT" -> switch (Objects.toString(i.component(), "")) {
                    case "BASE_RENT" -> 0;
                    case "UTILITY_PREPAYMENT", "HEATING_PREPAYMENT" -> 1;
                    default -> 3;
                };
                case "STATEMENT_BALANCE" -> 2;
                default -> 3;
            };
            v[slot] = v[slot].add(i.amount());
        }
        Map<Long, String> names = scope.units().stream()
                .collect(Collectors.toMap(ScopeUnit::propertyId, ScopeUnit::propertyName, (a, b) -> a));
        Map<YearMonth, Map<String, BigDecimal>> expenses = new TreeMap<>();
        List<OpenBill> open = new ArrayList<>();
        for (BillRow bill : repository.bills(scope.propertyIds(), scope.unitIds(), filter.firstDay(),
                filter.lastDay())) {
            if (bill.paidDate() != null && !bill.paidDate().isBefore(filter.firstDay())
                    && !bill.paidDate().isAfter(filter.lastDay())) {
                expenses.computeIfAbsent(YearMonth.from(bill.paidDate()), m -> new TreeMap<>())
                        .merge(bill.expenseGroup(), bill.grossAmount(), BigDecimal::add);
            } else if (bill.paidDate() == null && !bill.invoiceDate().isBefore(filter.firstDay())
                    && !bill.invoiceDate().isAfter(filter.lastDay())) {
                open.add(new OpenBill(bill.id(), bill.invoiceDate(), names.computeIfAbsent(bill.propertyId(), repository::propertyName),
                        bill.costTypeName(), bill.vendorName(), bill.grossAmount()));
            }
        }
        // Loan instalments by their due date, split into interest and repayment (requirement 070).
        for (LoanQuery.Instalment i : loans.instalments(scope.propertyIds(), filter.firstDay(), filter.lastDay())) {
            Map<String, BigDecimal> month = expenses.computeIfAbsent(YearMonth.from(i.dueDate()),
                    m -> new TreeMap<>());
            month.merge(LOAN_INTEREST, i.interest(), BigDecimal::add);
            month.merge(LOAN_REPAYMENT, i.repayment(), BigDecimal::add);
        }
        List<FinanceMonth> months = new ArrayList<>();
        for (YearMonth m = filter.from(); !m.isAfter(filter.to()) && !m.atDay(1).isAfter(today());
                m = m.plusMonths(1)) {
            BigDecimal[] v = income.getOrDefault(m, zeros(4));
            Map<String, BigDecimal> e = expenses.getOrDefault(m, Map.of());
            BigDecimal in = v[0].add(v[1]).add(v[2]).add(v[3]);
            BigDecimal out = e.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            months.add(new FinanceMonth(m, v[0], v[1], v[2], v[3], e, in, out, in.subtract(out)));
        }
        return new FinanceReport(months, open);
    }

    // Dashboard

    record DashboardCharts(List<VacancyMonth> vacancy, List<FinanceMonth> finances, List<ReceivedMonth> received) {
    }

    DashboardCharts dashboard(Long propertyId, boolean finance) {
        YearMonth to = YearMonth.from(today());
        Filter filter = new Filter(propertyId, null, to.minusMonths(11), to);
        Scope scope = scope(filter);
        List<VacancyMonth> vacancy = Letting.vacancy(scope.rented(), scope.leases(), filter.from(), filter.to(),
                today());
        return finance ? new DashboardCharts(vacancy, finances(filter).months(), List.of())
                : new DashboardCharts(vacancy, List.of(), received(filter).months());
    }

    // Helpers

    private static List<Integer> years(Filter filter) {
        List<Integer> years = new ArrayList<>();
        for (int y = filter.from().getYear(); y <= filter.to().getYear(); y++) {
            years.add(y);
        }
        return years;
    }

    private static BigDecimal rentedArea(Scope scope) {
        return scope.rented().stream().map(UnitInfo::area).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Map<Long, List<UnitInfo>> byProperty(List<UnitInfo> units) {
        return units.stream().collect(Collectors.groupingBy(UnitInfo::propertyId, LinkedHashMap::new,
                Collectors.toList()));
    }

    private static List<LeaseSpan> leasesOf(List<LeaseSpan> leases, Collection<UnitInfo> units) {
        Set<Long> ids = units.stream().map(UnitInfo::id).collect(Collectors.toSet());
        return leases.stream().filter(l -> l.unitIds().stream().anyMatch(ids::contains)).toList();
    }
}
