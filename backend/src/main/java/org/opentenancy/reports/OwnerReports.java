package org.opentenancy.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opentenancy.reports.Letting.LeaseSpan;
import org.opentenancy.reports.Letting.VacancyMonth;
import org.opentenancy.reports.ReportRepository.ScopeUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The letting figures of an owner's units for the owner portal (requirement 073): vacant days and lost base rent per
 * year, and the operating and heating costs per m² and month from the final utility statements, with the queries of
 * the staff reports (requirement 068) restricted to the owner's units. Units are named by number and location, never
 * by tenant.
 */
@Component
public class OwnerReports {

    public record OwnedUnit(long unitId, String name, String propertyName, boolean rented) {
    }

    public record UnitYear(long unitId, String unitName, String propertyName, int year, int vacantDays,
            BigDecimal lostBaseRent, BigDecimal costsPerSqmMonth) {
    }

    private final ReportRepository repository;
    private final ReportService reports;

    OwnerReports(ReportRepository repository, ReportService reports) {
        this.repository = repository;
        this.reports = reports;
    }

    /** The apartments and commercial units the owner owned in the last five years; rented if they had a lease. */
    @Transactional(readOnly = true)
    public List<OwnedUnit> units(long ownerId, LocalDate today) {
        List<ScopeUnit> units = rented(ownerId, today);
        List<LeaseSpan> leases = repository.leases(units.stream().map(ScopeUnit::id).toList(), today);
        return units.stream().map(u -> new OwnedUnit(u.id(), u.name(), u.propertyName(),
                leases.stream().anyMatch(l -> l.unitIds().contains(u.id())))).toList();
    }

    /** Vacancy and costs per unit and year of the last five years; {@code unitId} limits them to one unit. */
    @Transactional(readOnly = true)
    public List<UnitYear> years(long ownerId, Long unitId, LocalDate today) {
        List<ScopeUnit> units = rented(ownerId, today).stream().filter(u -> unitId == null || u.id() == unitId)
                .toList();
        List<LeaseSpan> leases = repository.leases(units.stream().map(ScopeUnit::id).toList(), today);
        int firstYear = today.getYear() - 4;
        Map<String, BigDecimal> costs = reports.costsPerUnit(new ReportService.Filter(null, ownerId,
                YearMonth.of(firstYear, 1), YearMonth.from(today))).units().stream()
                .collect(Collectors.toMap(c -> c.unitId() + "/" + c.year(), ReportService.UnitCosts::perSqmMonth,
                        (a, b) -> a));
        List<UnitYear> result = new ArrayList<>();
        for (ScopeUnit unit : units) {
            for (int year = firstYear; year <= today.getYear(); year++) {
                YearMonth to = year == today.getYear() ? YearMonth.from(today) : YearMonth.of(year, 12);
                List<VacancyMonth> months = Letting.vacancy(List.of(unit.info()), leases, YearMonth.of(year, 1), to,
                        today);
                int vacantDays = 0;
                BigDecimal lost = BigDecimal.ZERO;
                for (VacancyMonth m : months) {
                    lost = lost.add(m.lostBaseRent());
                    if (unit.area() != null && unit.area().signum() > 0) {
                        int days = m.month().equals(YearMonth.from(today)) ? today.getDayOfMonth()
                                : m.month().lengthOfMonth();
                        vacantDays += m.rate().multiply(BigDecimal.valueOf(days))
                                .divide(BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP).intValue();
                    }
                }
                result.add(new UnitYear(unit.id(), unit.name(), unit.propertyName(), year, vacantDays, lost,
                        costs.get(unit.id() + "/" + year)));
            }
        }
        result.sort(Comparator.comparing(UnitYear::propertyName).thenComparing(UnitYear::unitName)
                .thenComparing(UnitYear::year));
        return result;
    }

    private List<ScopeUnit> rented(long ownerId, LocalDate today) {
        return repository.units(null, ownerId, LocalDate.of(today.getYear() - 4, 1, 1), today).stream()
                .filter(u -> ReportRepository.RENTED_SPACE.contains(u.type())).toList();
    }
}
