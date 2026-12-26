package org.opentenancy.shared.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class BusinessDaysTest {

    private static final Path SOURCES = Path.of("src/main/java");

    /** Today in the zone of the server, which runs in UTC. */
    private static final Pattern TODAY_OF_THE_SERVER = Pattern
            .compile("LocalDate\\.now\\(\\)|YearMonth\\.now\\(\\)|currentLocalDate\\(\\)");

    @Test
    void theDayChangesAtMidnightInBerlin() {
        // Winter: one hour before midnight in UTC; summer: two hours.
        assertThat(BusinessDays.dayOf(OffsetDateTime.parse("2026-12-25T22:59:59Z"))).isEqualTo("2026-12-25");
        assertThat(BusinessDays.dayOf(OffsetDateTime.parse("2026-12-25T23:00:00Z"))).isEqualTo("2026-12-26");
        assertThat(BusinessDays.dayOf(OffsetDateTime.parse("2026-07-01T21:59:59Z"))).isEqualTo("2026-07-01");
        assertThat(BusinessDays.dayOf(OffsetDateTime.parse("2026-07-01T22:00:00Z"))).isEqualTo("2026-07-02");
    }

    @Test
    void theStartOfADayIsItsFirstMoment() {
        LocalDate day = LocalDate.of(2026, 7, 2);

        assertThat(BusinessDays.startOf(day).toInstant()).isEqualTo("2026-07-01T22:00:00Z");
        assertThat(BusinessDays.dayOf(BusinessDays.startOf(day))).isEqualTo(day);
    }

    @Test
    void theApplicationNeverTakesTodayFromTheZoneOfTheServer() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            List<Path> found = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> TODAY_OF_THE_SERVER.matcher(read(f)).find()).toList();
            assertThat(found).isEmpty();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
