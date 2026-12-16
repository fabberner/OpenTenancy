package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.Consumption.MeterReadings;
import org.opentenancy.property.Consumption.Reading;
import org.opentenancy.property.Consumption.Result;
import org.junit.jupiter.api.Test;

/** Hand-calculated examples of requirement 013. */
class ConsumptionTest {

    private static final List<Reading> YEAR = List.of(reading("2027-01-01", "120.000"), reading("2027-12-31",
            "170.000"));

    @Test
    void moveOutWithoutReadingIsInterpolatedByDays() {
        // 50.000 m³ in 364 days; 30 June is 180 days after 1 January: 50.000 × 180 / 364 = 24.7252… → 24.725.
        Result untilMoveOut = Consumption.of(YEAR, date("2027-01-01"), date("2027-06-30"));
        assertThat(untilMoveOut.value()).isEqualByComparingTo("24.725");
        assertThat(untilMoveOut.estimated()).isTrue();

        // The rest of the year: 50.000 × 184 / 364 = 25.2747… → 25.275; together 50.000.
        assertThat(Consumption.of(YEAR, date("2027-06-30"), date("2027-12-31")).value())
                .isEqualByComparingTo("25.275");
    }

    @Test
    void readingsOnTheBoundariesAreExact() {
        Result year = Consumption.of(YEAR, date("2027-01-01"), date("2027-12-31"));
        assertThat(year.value()).isEqualByComparingTo("50.000");
        assertThat(year.estimated()).isFalse();
    }

    @Test
    void periodsBeyondTheReadingsAreExtrapolated() {
        // Same rate (50/364 per day) for the 7 days after the last reading: 50.000 × 7 / 364 = 0.9615… → 0.962.
        assertThat(Consumption.of(YEAR, date("2027-12-31"), date("2028-01-07")).value())
                .isEqualByComparingTo("0.962");
    }

    @Test
    void consumptionContinuesAcrossAMeterReplacement() {
        // Old meter: 100.000 on 1 Jan, final reading 130.000 on 1 Jul. New meter: start 0.000 on 1 Jul, 25.000 on
        // 31 Dec. Year: 30.000 + 25.000 = 55.000.
        MeterReadings old = new MeterReadings(null, date("2027-07-01"),
                List.of(reading("2027-01-01", "100.000"), reading("2027-07-01", "130.000")));
        MeterReadings replacement = new MeterReadings(date("2027-07-01"), null,
                List.of(reading("2027-07-01", "0.000"), reading("2027-12-31", "25.000")));

        Result year = Consumption.ofMeters(List.of(old, replacement), date("2027-01-01"), date("2027-12-31"));
        assertThat(year.value()).isEqualByComparingTo("55.000");
        assertThat(year.estimated()).isFalse();
    }

    @Test
    void oneReadingIsNotEnough() {
        Result result = Consumption.of(List.of(reading("2027-01-01", "120.000")), date("2027-01-01"),
                date("2027-06-30"));
        assertThat(result.missing()).isTrue();
        assertThat(Consumption.ofMeters(List.of(), date("2027-01-01"), date("2027-12-31")).missing()).isTrue();
    }

    /**
     * Requirement 213 (decisions 603, 604): every estimated value is a gap with the days to the nearest real reading;
     * more than 7 days is missing.
     */
    @Test
    void gapsNameTheDateAndTheDistanceToTheNearestReading() {
        MeterReadings year = new MeterReadings(7L, "WZ-1", null, null, YEAR);
        // Move-out on 30.06.: 180 days from 01.01., the nearest reading – missing.
        Result untilMoveOut = Consumption.ofMeters(List.of(year), date("2027-01-01"), date("2027-06-30"));
        assertThat(untilMoveOut.gaps()).containsExactly(new Consumption.Gap(7L, "WZ-1", date("2027-06-30"),
                Consumption.Boundary.TO, 180L));
        assertThat(untilMoveOut.gaps().getFirst().missing()).isTrue();
        // Start on 08.01. and end on 24.12.: 7 days away each – still enough (decision 604).
        Result within = Consumption.ofMeters(List.of(year), date("2027-01-08"), date("2027-12-24"));
        assertThat(within.gaps()).extracting(Consumption.Gap::days).containsExactly(7L, 7L);
        assertThat(within.gaps()).noneMatch(Consumption.Gap::missing);
        // 8 days: missing.
        assertThat(Consumption.ofMeters(List.of(year), date("2027-01-09"), date("2027-12-31")).gaps().getFirst()
                .missing()).isTrue();
        // Extrapolated beyond the last reading: 14 days after 31.12. – missing, at the end (TO).
        Result beyond = Consumption.ofMeters(List.of(year), date("2027-12-31"), date("2028-01-14"));
        assertThat(beyond.gaps()).containsExactly(new Consumption.Gap(7L, "WZ-1", date("2028-01-14"),
                Consumption.Boundary.TO, 14L));
        // Readings on the boundaries: no gaps.
        assertThat(Consumption.ofMeters(List.of(year), date("2027-01-01"), date("2027-12-31")).gaps()).isEmpty();
    }

    @Test
    void gapsOfAReplacedMeterAreItsRemovalAndInstallation() {
        // Old meter removed on 01.07. with its last reading on 01.05. (61 days); the new one installed on 01.07.
        // with its first reading on 05.07. (4 days); a third meter installed on 01.10. never read.
        MeterReadings old = new MeterReadings(1L, "OLD", null, date("2027-07-01"),
                List.of(reading("2027-01-01", "100.000"), reading("2027-05-01", "120.000")));
        MeterReadings replacement = new MeterReadings(2L, "NEW", date("2027-07-01"), null,
                List.of(reading("2027-07-05", "1.000"), reading("2027-12-31", "25.000")));
        MeterReadings unread = new MeterReadings(3L, "UNREAD", date("2027-10-01"), null, List.of());

        Result year = Consumption.ofMeters(List.of(old, replacement, unread), date("2027-01-01"), date("2027-12-31"));
        assertThat(year.gaps()).containsExactly(
                new Consumption.Gap(1L, "OLD", date("2027-07-01"), Consumption.Boundary.REMOVAL, 61L),
                new Consumption.Gap(2L, "NEW", date("2027-07-01"), Consumption.Boundary.INSTALLATION, 4L),
                new Consumption.Gap(3L, "UNREAD", date("2027-10-01"), Consumption.Boundary.INSTALLATION, null),
                new Consumption.Gap(3L, "UNREAD", date("2027-12-31"), Consumption.Boundary.TO, null));
        assertThat(year.gaps()).extracting(Consumption.Gap::missing).containsExactly(true, false, true, true);
        assertThat(year.value()).isNotNull();
    }

    private static Reading reading(String date, String value) {
        return new Reading(date(date), new BigDecimal(value));
    }

    private static LocalDate date(String value) {
        return LocalDate.parse(value);
    }
}
