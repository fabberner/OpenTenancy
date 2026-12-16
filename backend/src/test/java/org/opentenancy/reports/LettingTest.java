package org.opentenancy.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.opentenancy.reports.Letting.LeaseSpan;
import org.opentenancy.reports.Letting.Tenure;
import org.opentenancy.reports.Letting.TurnoverYear;
import org.opentenancy.reports.Letting.UnitInfo;
import org.opentenancy.reports.Letting.VacancyMonth;
import org.junit.jupiter.api.Test;

/**
 * Vacancy and turnover with the example of requirement 068: three units A 60 m², B 90 m², C 50 m²; the lease of C
 * (base rent 500.00) ends on 30 June 2026, the next one starts on 1 September 2026.
 */
class LettingTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-11-28");
    private static final List<UnitInfo> UNITS = List.of(unit(1, "60"), unit(2, "90"), unit(3, "50"));
    private static final List<LeaseSpan> LEASES = List.of(
            lease(11, 1, "2020-01-01", null, "600.00"),
            lease(12, 2, "2018-04-01", null, "850.00"),
            lease(13, 3, "2021-07-01", "2026-06-30", "500.00"),
            lease(14, 3, "2026-09-01", null, "540.00"));

    @Test
    void julyIsAQuarterVacantByAreaAndLosesTheWholeBaseRent() {
        List<VacancyMonth> months = Letting.vacancy(UNITS, LEASES, YearMonth.of(2026, 6), YearMonth.of(2026, 9),
                TODAY);

        // June: all let. July and August: C vacant, 50 ÷ 200 = 25.0 %, 500.00 × 31 ÷ 31 = 500.00. September: let.
        assertThat(months).extracting(VacancyMonth::rate).containsExactly(new BigDecimal("0.0"),
                new BigDecimal("25.0"), new BigDecimal("25.0"), new BigDecimal("0.0"));
        assertThat(months.get(1).lostBaseRent()).isEqualByComparingTo("500.00");
        assertThat(months.get(1).vacantUnits()).isEqualTo(1);
        assertThat(months.get(1).vacantArea()).isEqualByComparingTo("50");
    }

    @Test
    void partOfAMonthCountsByDays() {
        // Lease of C ends on 15 July instead: 16 of 31 days vacant.
        List<LeaseSpan> leases = List.of(LEASES.get(0), LEASES.get(1),
                lease(13, 3, "2021-07-01", "2026-07-15", "500.00"));

        VacancyMonth july = Letting.vacancy(UNITS, leases, YearMonth.of(2026, 7), YearMonth.of(2026, 7), TODAY)
                .getFirst();

        // 50 × 16 ÷ (200 × 31) = 12.90 % → 12.9; 500.00 × 16 ÷ 31 = 258.06.
        assertThat(july.rate()).isEqualByComparingTo("12.9");
        assertThat(july.lostBaseRent()).isEqualByComparingTo("258.06");
    }

    @Test
    void theCurrentMonthEndsToday() {
        List<VacancyMonth> months = Letting.vacancy(UNITS, LEASES, YearMonth.of(2026, 11), YearMonth.of(2027, 1),
                TODAY);

        assertThat(months).extracting(VacancyMonth::month).containsExactly(YearMonth.of(2026, 11));
    }

    @Test
    void turnoverAndVacancyDaysBetweenLeases() {
        List<TurnoverYear> years = Letting.turnover(UNITS, LEASES, 2025, 2026, TODAY);

        assertThat(years.getFirst().moveOuts()).isZero();
        TurnoverYear year = years.get(1);
        // 1 move-out of 3 units = 33.3 %; vacant from 1 July to 31 August = 62 days.
        assertThat(year.moveOuts()).isEqualTo(1);
        assertThat(year.rate()).isEqualByComparingTo("33.3");
        assertThat(year.averageVacancyDays()).isEqualByComparingTo("62.0");
        assertThat(year.partial()).isTrue();
    }

    @Test
    void tenureOfEndedAndRunningLeases() {
        Tenure tenure = Letting.tenure(LEASES, TODAY);

        // Ended: 1.7.2021–30.6.2026 = 1,826 days ÷ 365.25 = 5.0 years.
        assertThat(tenure.ended()).isEqualTo(1);
        assertThat(tenure.endedYears()).isEqualByComparingTo("5.0");
        // Running: 2,524 + 3,164 + 89 days ÷ (3 × 365.25) = 5.27 → 5.3 years.
        assertThat(tenure.running()).isEqualTo(3);
        assertThat(tenure.runningYears()).isEqualByComparingTo("5.3");
    }

    private static UnitInfo unit(long id, String area) {
        return new UnitInfo(id, "W" + id, "APARTMENT", 1, "Lindenhof", new BigDecimal(area));
    }

    private static LeaseSpan lease(long id, long unit, String start, String end, String rent) {
        return new LeaseSpan(id, List.of(unit), LocalDate.parse(start), end == null ? null : LocalDate.parse(end),
                new BigDecimal(rent));
    }
}
