package org.opentenancy.appointments;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.appointments.IcsWriter.Event;
import org.opentenancy.appointments.IcsWriter.Method;
import org.junit.jupiter.api.Test;

/** iCalendar output of requirement 177, checked by hand against RFC 5545. */
class IcsWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Test
    void anInvitationInSummerTimeIsWrittenInBerlinTimeWithOrganizerAndAttendee() {
        // 15 July 2026 08:00 UTC = 10:00 CEST.
        Event event = Event.timed("a1b2", 0, Instant.parse("2026-07-15T08:00:00Z"),
                Instant.parse("2026-07-15T09:00:00Z"), "Übergabe Whg. 3, Lindenweg 5", "Lindenweg 5, Berlin",
                null, null).withOrganizer("Demo Verwaltung", "info@example.org", List.of("mia@example.org"), false);

        // Lines longer than 75 octets are folded; unfolded for the comparison.
        String ics = IcsWriter.write(Method.REQUEST, null, List.of(event), NOW).replace("\r\n ", "");

        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n").contains("METHOD:REQUEST\r\n")
                .contains("DTSTART;TZID=Europe/Berlin:20260715T100000\r\n")
                .contains("DTEND;TZID=Europe/Berlin:20260715T110000\r\n")
                .contains("DTSTAMP:20261206T100000Z\r\n")
                .contains("LOCATION:Lindenweg 5\\, Berlin\r\n")
                .contains("ORGANIZER;CN=\"Demo Verwaltung\":mailto:info@example.org\r\n")
                .contains("ATTENDEE;ROLE=REQ-PARTICIPANT;PARTSTAT=NEEDS-ACTION;RSVP=FALSE:mailto:mia@example.org\r\n")
                .contains("STATUS:CONFIRMED\r\n").contains("BEGIN:VTIMEZONE").endsWith("END:VCALENDAR\r\n");
    }

    @Test
    void winterTimeAndAnUpdateWithAHigherSequenceAndACancellation() {
        // 10 January 2027 09:30 UTC = 10:30 CET.
        Event event = Event.timed("x", 2, Instant.parse("2027-01-10T09:30:00Z"),
                Instant.parse("2027-01-10T10:00:00Z"), "Ablesung", null, null, null)
                .withOrganizer("V", "v@example.org", List.of(), true);

        String ics = IcsWriter.write(Method.CANCEL, null, List.of(event), NOW);

        assertThat(ics).contains("METHOD:CANCEL\r\n").contains("SEQUENCE:2\r\n")
                .contains("DTSTART;TZID=Europe/Berlin:20270110T103000\r\n").contains("STATUS:CANCELLED\r\n");
    }

    @Test
    void allDayEventsEndTheNextDayAndTextIsEscaped() {
        Event task = Event.allDay("task-7", LocalDate.of(2026, 12, 31), "Frist; Abrechnung, 2025",
                "Zeile 1\nZeile 2", "https://app.example.org/tasks");

        String ics = IcsWriter.write(Method.NONE, "OpenTenancy", List.of(task), NOW);

        assertThat(ics).doesNotContain("METHOD:").contains("X-WR-CALNAME:OpenTenancy\r\n")
                .contains("DTSTART;VALUE=DATE:20261231\r\n").contains("DTEND;VALUE=DATE:20270101\r\n")
                .contains("SUMMARY:Frist\\; Abrechnung\\, 2025\r\n").contains("DESCRIPTION:Zeile 1\\nZeile 2\r\n");
    }

    @Test
    void longLinesAreFoldedAt75OctetsWithoutBreakingACharacter() {
        StringBuilder ics = new StringBuilder();
        String summary = "SUMMARY:" + "ä".repeat(60);
        IcsWriter.line(ics, summary);

        String[] lines = ics.toString().split("\r\n");
        assertThat(lines).hasSizeGreaterThan(1);
        for (String line : lines) {
            assertThat(line.getBytes(StandardCharsets.UTF_8)).hasSizeLessThanOrEqualTo(75);
        }
        assertThat(lines[1]).startsWith(" ");
        assertThat(ics.toString().replace("\r\n ", "").strip()).isEqualTo(summary);
    }
}
