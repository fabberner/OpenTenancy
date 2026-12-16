package org.opentenancy.reports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Vacancy, tenure and turnover (requirement 068, decisions 228, 229); pure calculations.
 *
 * <ul>
 *   <li>A unit is vacant on a day without an activated lease covering it (decision 68). The vacancy rate of a month
 *       is the vacant area-days divided by all area-days of the month.</li>
 *   <li>The lost base rent of a unit in a month is the base rent of its last lease started before × vacant days ÷
 *       days of the month, rounded to cents per unit and month; units never let lose nothing.</li>
 *   <li>The turnover rate of a year is the move-outs of the year divided by the units in scope.</li>
 * </ul>
 */
final class Letting {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal DAYS_PER_YEAR = new BigDecimal("365.25");

    private Letting() {
    }

    /** An apartment or commercial unit; {@code area} may be empty. */
    record UnitInfo(long id, String name, String type, long propertyId, String propertyName, BigDecimal area) {
    }

    /** An activated lease with its units and the base rent of its last term. */
    record LeaseSpan(long leaseId, List<Long> unitIds, LocalDate start, LocalDate end, BigDecimal baseRent) {

        LeaseSpan {
            unitIds = List.copyOf(unitIds);
        }

        boolean covers(LocalDate day) {
            return !start.isAfter(day) && (end == null || !end.isBefore(day));
        }
    }

    /** Vacancy of one month; {@code rate} in percent with one decimal. */
    record VacancyMonth(YearMonth month, BigDecimal rate, BigDecimal vacantArea, BigDecimal lostBaseRent,
            int vacantUnits) {
    }

    /** Move-outs of a year; {@code partial} for the current year. */
    record TurnoverYear(int year, int units, int moveOuts, BigDecimal rate, BigDecimal averageVacancyDays,
            boolean partial) {
    }

    /** Average tenure in years (one decimal) of ended and of running leases. */
    record Tenure(BigDecimal endedYears, int ended, BigDecimal runningYears, int running) {
    }

    static List<VacancyMonth> vacancy(List<UnitInfo> units, List<LeaseSpan> leases, YearMonth from, YearMonth to,
            LocalDate today) {
        Map<Long, List<LeaseSpan>> byUnit = byUnit(leases);
        List<VacancyMonth> months = new ArrayList<>();
        for (YearMonth month = from; !month.isAfter(to) && !month.atDay(1).isAfter(today);
                month = month.plusMonths(1)) {
            LocalDate last = month.atEndOfMonth().isAfter(today) ? today : month.atEndOfMonth();
            BigDecimal areaDays = BigDecimal.ZERO;
            BigDecimal vacantAreaDays = BigDecimal.ZERO;
            BigDecimal lost = BigDecimal.ZERO;
            BigDecimal vacantAreaAtEnd = BigDecimal.ZERO;
            int vacantAtEnd = 0;
            for (UnitInfo unit : units) {
                List<LeaseSpan> ofUnit = byUnit.getOrDefault(unit.id(), List.of());
                BigDecimal area = unit.area() == null ? BigDecimal.ZERO : unit.area();
                int vacantDays = 0;
                int days = 0;
                for (LocalDate day = month.atDay(1); !day.isAfter(last); day = day.plusDays(1)) {
                    days++;
                    LocalDate d = day;
                    if (ofUnit.stream().noneMatch(l -> l.covers(d))) {
                        vacantDays++;
                    }
                }
                areaDays = areaDays.add(area.multiply(BigDecimal.valueOf(days)));
                vacantAreaDays = vacantAreaDays.add(area.multiply(BigDecimal.valueOf(vacantDays)));
                if (vacantDays > 0) {
                    BigDecimal rent = lastBaseRent(ofUnit, last).orElse(BigDecimal.ZERO);
                    lost = lost.add(rent.multiply(BigDecimal.valueOf(vacantDays))
                            .divide(BigDecimal.valueOf(month.lengthOfMonth()), 2, RoundingMode.HALF_UP));
                }
                if (ofUnit.stream().noneMatch(l -> l.covers(last))) {
                    vacantAtEnd++;
                    vacantAreaAtEnd = vacantAreaAtEnd.add(area);
                }
            }
            months.add(new VacancyMonth(month, percent(vacantAreaDays, areaDays), vacantAreaAtEnd, lost,
                    vacantAtEnd));
        }
        return months;
    }

    static List<TurnoverYear> turnover(List<UnitInfo> units, List<LeaseSpan> leases, int fromYear, int toYear,
            LocalDate today) {
        Map<Long, List<LeaseSpan>> byUnit = byUnit(leases);
        List<TurnoverYear> years = new ArrayList<>();
        for (int year = fromYear; year <= toYear && year <= today.getYear(); year++) {
            int y = year;
            List<LeaseSpan> ended = leases.stream()
                    .filter(l -> l.end() != null && l.end().getYear() == y && l.end().isBefore(today))
                    .toList();
            List<Long> gaps = new ArrayList<>();
            for (LeaseSpan lease : ended) {
                for (long unitId : lease.unitIds()) {
                    byUnit.getOrDefault(unitId, List.of()).stream()
                            .filter(next -> next.start().isAfter(lease.end()) && !next.start().isAfter(today))
                            .min(Comparator.comparing(LeaseSpan::start))
                            .ifPresent(next -> gaps.add(ChronoUnit.DAYS.between(lease.end(), next.start()) - 1));
                }
            }
            BigDecimal averageGap = gaps.isEmpty() ? null
                    : BigDecimal.valueOf(gaps.stream().mapToLong(Long::longValue).sum())
                            .divide(BigDecimal.valueOf(gaps.size()), 1, RoundingMode.HALF_UP);
            BigDecimal rate = units.isEmpty() ? BigDecimal.ZERO
                    : percent(BigDecimal.valueOf(ended.size()), BigDecimal.valueOf(units.size()));
            years.add(new TurnoverYear(year, units.size(), ended.size(), rate, averageGap,
                    year == today.getYear()));
        }
        return years;
    }

    static Tenure tenure(List<LeaseSpan> leases, LocalDate today) {
        List<LeaseSpan> ended = leases.stream().filter(l -> l.end() != null && l.end().isBefore(today)).toList();
        List<LeaseSpan> running = leases.stream().filter(l -> l.covers(today)).toList();
        return new Tenure(averageYears(ended.stream()
                        .map(l -> ChronoUnit.DAYS.between(l.start(), l.end()) + 1).toList()), ended.size(),
                averageYears(running.stream().map(l -> ChronoUnit.DAYS.between(l.start(), today) + 1).toList()),
                running.size());
    }

    private static BigDecimal averageYears(List<Long> days) {
        if (days.isEmpty()) {
            return null;
        }
        BigDecimal total = BigDecimal.valueOf(days.stream().mapToLong(Long::longValue).sum());
        return total.divide(DAYS_PER_YEAR.multiply(BigDecimal.valueOf(days.size())), 1, RoundingMode.HALF_UP);
    }

    private static Optional<BigDecimal> lastBaseRent(List<LeaseSpan> leases, LocalDate day) {
        return leases.stream().filter(l -> !l.start().isAfter(day))
                .max(Comparator.comparing(LeaseSpan::start).thenComparing(LeaseSpan::leaseId))
                .map(LeaseSpan::baseRent);
    }

    private static Map<Long, List<LeaseSpan>> byUnit(List<LeaseSpan> leases) {
        return leases.stream().flatMap(l -> l.unitIds().stream().map(u -> Map.entry(u, l)))
                .collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        if (whole.signum() == 0) {
            return BigDecimal.ZERO.setScale(1);
        }
        return part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }
}
