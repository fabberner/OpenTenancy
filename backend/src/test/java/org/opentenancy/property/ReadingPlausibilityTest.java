package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.ReadingPlausibility.Check;
import org.opentenancy.property.ReadingPlausibility.Level;
import org.opentenancy.property.ReadingPlausibility.Reading;
import org.junit.jupiter.api.Test;

/** Plausibility of tenant readings (requirement 060, decision 181) with the reference example of phase-10.md. */
class ReadingPlausibilityTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 7, 1);
    private static final LocalDate LEASE_START = LocalDate.of(2025, 1, 1);
    /** Cold water meter KW-0815: 950.000 m³ on 31.12.2025 and 1,000.000 m³ on 31.12.2026. */
    private static final List<Reading> HISTORY = List.of(
            new Reading(LocalDate.of(2025, 12, 31), new BigDecimal("950.000")),
            new Reading(LocalDate.of(2026, 12, 31), new BigDecimal("1000.000")));

    private static Check check(String date, String value) {
        return ReadingPlausibility.check(HISTORY, LocalDate.parse(date), new BigDecimal(value), MeasurementUnit.M3,
                LEASE_START, TODAY);
    }

    @Test
    void theReferenceExampleIsUnusuallyHigh() {
        // Reference: 50.000 m³ / 365 days = 0.13699 m³/day; current: 75.500 m³ / 181 days = 0.41713 m³/day;
        // factor 0.41713 / 0.13699 = 3.045 > 2.0.
        Check check = check("2027-06-30", "1075.500");

        assertThat(check.refused()).isFalse();
        assertThat(check.level()).isEqualTo(Level.HIGH);
        assertThat(check.factor()).isEqualByComparingTo("3.045");
    }

    @Test
    void anUsualConsumptionIsOk() {
        // 25.000 m³ / 181 days = 0.13812 m³/day; factor 1.008.
        Check check = check("2027-06-30", "1025.000");

        assertThat(check.level()).isEqualTo(Level.OK);
        assertThat(check.factor()).isEqualByComparingTo("1.008");
    }

    @Test
    void aVeryLowConsumptionIsUnusuallyLow() {
        // 5.000 m³ / 181 days = 0.02762 m³/day; factor 0.202 < 0.5.
        Check check = check("2027-06-30", "1005.000");

        assertThat(check.level()).isEqualTo(Level.LOW);
        assertThat(check.factor()).isEqualByComparingTo("0.202");
    }

    @Test
    void aLowerValueIsRefusedWithoutAFactor() {
        Check check = check("2027-06-30", "999.999");

        assertThat(check.errors()).containsExactly("LowerThanLastReading");
        assertThat(check.factor()).isNull();
    }

    @Test
    void datesInTheFutureBeforeTheLeaseOrNotAfterTheLastReadingAreRefused() {
        assertThat(check("2027-07-02", "1010").errors()).containsExactly("FutureDate");
        assertThat(check("2026-12-31", "1000").errors()).containsExactly("NotAfterLastReading");
        assertThat(ReadingPlausibility.check(List.of(), LocalDate.of(2024, 12, 31), BigDecimal.ONE,
                MeasurementUnit.M3, LEASE_START, TODAY).errors()).containsExactly("BeforeLease");
    }

    @Test
    void decimalsFollowTheMeasurementUnit() {
        assertThat(check("2027-06-30", "1025.0001").errors()).containsExactly("TooManyDecimals");
        assertThat(ReadingPlausibility.check(List.of(), TODAY, new BigDecimal("12.5"), MeasurementUnit.UNITS,
                LEASE_START, TODAY).errors()).containsExactly("TooManyDecimals");
        assertThat(ReadingPlausibility.check(List.of(), TODAY, new BigDecimal("12.000"), MeasurementUnit.UNITS,
                LEASE_START, TODAY).errors()).isEmpty();
    }

    @Test
    void withoutTwoReadingsOrConsumptionThereIsNoFactor() {
        Check one = ReadingPlausibility.check(HISTORY.subList(1, 2), TODAY, new BigDecimal("1100"),
                MeasurementUnit.M3, LEASE_START, TODAY);
        assertThat(one.level()).isEqualTo(Level.NO_HISTORY);
        assertThat(one.factor()).isNull();

        Check flat = ReadingPlausibility.check(List.of(new Reading(LocalDate.of(2025, 12, 31), BigDecimal.TEN),
                new Reading(LocalDate.of(2026, 12, 31), BigDecimal.TEN)), TODAY, new BigDecimal("11"),
                MeasurementUnit.M3, LEASE_START, TODAY);
        assertThat(flat.level()).isEqualTo(Level.NO_HISTORY);
    }

    @Test
    void correctedValuesOfTheReferenceExampleAreCheckedAgainstTheReadingsBeforeTheDate() {
        // Requirement 220 (L29): reported 1,035.000 on 30/06/2027 -> 35.000 / 181 = 0.193370 a day, factor 1.412;
        // corrected 1,075.500 -> 75.500 / 181 = 0.417127, factor 3.045; corrected 1,030.000 -> 30.000 / 181 =
        // 0.165746, factor 1.210. A later reading (31/12/2027) and "today" before the date are ignored.
        List<Reading> stored = List.of(HISTORY.get(0), HISTORY.get(1),
                new Reading(LocalDate.of(2027, 12, 31), new BigDecimal("1200.000")));
        LocalDate date = LocalDate.of(2027, 6, 30);

        Check reported = ReadingPlausibility.checkOn(stored, date, new BigDecimal("1035.000"), MeasurementUnit.M3);
        Check high = ReadingPlausibility.checkOn(stored, date, new BigDecimal("1075.500"), MeasurementUnit.M3);
        Check usual = ReadingPlausibility.checkOn(stored, date, new BigDecimal("1030.000"), MeasurementUnit.M3);

        assertThat(reported.level()).isEqualTo(Level.OK);
        assertThat(reported.factor()).isEqualByComparingTo("1.412");
        assertThat(high.errors()).isEmpty();
        assertThat(high.level()).isEqualTo(Level.HIGH);
        assertThat(high.factor()).isEqualByComparingTo("3.045");
        assertThat(usual.level()).isEqualTo(Level.OK);
        assertThat(usual.factor()).isEqualByComparingTo("1.210");
    }
}
