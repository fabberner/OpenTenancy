package org.opentenancy.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.opentenancy.transfer.ExportScheduleRepository.Schedule;
import org.opentenancy.transfer.ExportScheduleRepository.Settings;
import org.opentenancy.transfer.TransferRepository.Kind;
import org.opentenancy.transfer.TransferRepository.Status;
import org.opentenancy.transfer.TransferRepository.Transfer;

/** When the automatic export is due (requirement 206, decisions 584 and 586). 13 December 2026 is a Sunday. */
class ExportFrequencyTest {

    @ParameterizedTest
    @CsvSource({
            "DAILY,   2026-12-16T10:00, 2026-12-16T05:00, 2026-12-17T05:00",
            "DAILY,   2026-12-16T04:59, 2026-12-15T05:00, 2026-12-16T05:00",
            "DAILY,   2026-12-16T05:00, 2026-12-16T05:00, 2026-12-17T05:00",
            "WEEKLY,  2026-12-16T10:00, 2026-12-13T05:00, 2026-12-20T05:00",
            "WEEKLY,  2026-12-13T04:00, 2026-12-06T05:00, 2026-12-13T05:00",
            "MONTHLY, 2026-12-16T10:00, 2026-12-01T05:00, 2027-01-01T05:00",
            "MONTHLY, 2027-01-01T03:00, 2026-12-01T05:00, 2027-01-01T05:00",
            // 5:00 in Berlin, also across the change to summer time on 28 March 2027.
            "DAILY,   2027-03-28T10:00, 2027-03-28T05:00, 2027-03-29T05:00",
    })
    void timesOfTheSchedule(ExportFrequency frequency, LocalDateTime now, LocalDateTime last, LocalDateTime next) {
        assertThat(frequency.last(berlin(now))).isEqualTo(berlin(last));
        assertThat(frequency.next(berlin(now))).isEqualTo(berlin(next));
    }

    @Test
    void anExportIsDueOnceATimeHasPassedSinceTheLastOne() {
        Schedule weekly = schedule(true, ExportFrequency.WEEKLY, "2026-12-01T12:00");

        assertThat(due(weekly, transfer(Status.DONE, "2026-12-06T05:00"), "2026-12-13T04:59")).isFalse();
        assertThat(due(weekly, transfer(Status.DONE, "2026-12-06T05:00"), "2026-12-13T05:00")).isTrue();
        assertThat(due(weekly, transfer(Status.QUEUED, "2026-12-13T05:00"), "2026-12-13T05:01")).isFalse();
        // The computer was off on Sunday: made up for on Wednesday.
        assertThat(due(weekly, transfer(Status.DONE, "2026-12-06T05:00"), "2026-12-16T09:00")).isTrue();
    }

    @Test
    void savingTheSettingsDoesNotStartAnExportForATimeBefore() {
        Schedule saved = schedule(true, ExportFrequency.DAILY, "2026-12-16T12:00");

        assertThat(due(saved, Optional.empty(), "2026-12-16T12:01")).isFalse();
        assertThat(due(saved, Optional.empty(), "2026-12-17T05:00")).isTrue();
    }

    @Test
    void aFailedExportIsTriedAgainTheNextDay() {
        Schedule monthly = schedule(true, ExportFrequency.MONTHLY, "2026-11-01T12:00");

        assertThat(due(monthly, transfer(Status.FAILED, "2026-12-01T05:00"), "2026-12-01T20:00")).isFalse();
        assertThat(due(monthly, transfer(Status.FAILED, "2026-12-01T05:00"), "2026-12-02T05:00")).isTrue();
        assertThat(due(monthly, transfer(Status.DONE, "2026-12-01T05:00"), "2026-12-02T05:00")).isFalse();
    }

    @Test
    void nothingIsDueWhileTheScheduleIsSwitchedOff() {
        assertThat(due(schedule(false, ExportFrequency.DAILY, "2026-12-01T12:00"), Optional.empty(),
                "2026-12-16T12:00")).isFalse();
    }

    private static boolean due(Schedule schedule, Optional<Transfer> last, String now) {
        return ExportScheduleService.due(schedule, last, berlin(LocalDateTime.parse(now)));
    }

    private static Schedule schedule(boolean enabled, ExportFrequency frequency, String savedAt) {
        return new Schedule(new Settings(enabled, frequency, true, 4), null, berlin(LocalDateTime.parse(savedAt)), 0);
    }

    private static Optional<Transfer> transfer(Status status, String createdAt) {
        return Optional.of(new Transfer(1, Kind.AUTOMATIC, status, null, null, Map.of(), null, null, null,
                berlin(LocalDateTime.parse(createdAt)), null, null, null));
    }

    private static Instant berlin(LocalDateTime time) {
        return time.atZone(ZoneId.of("Europe/Berlin")).toInstant();
    }
}
