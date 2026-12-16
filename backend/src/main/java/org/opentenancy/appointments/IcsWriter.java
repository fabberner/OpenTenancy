package org.opentenancy.appointments;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Writes iCalendar files (RFC 5545) for invitations and the feed (requirement 177). Pure: times are written in
 * Europe/Berlin with a VTIMEZONE block (summer and winter time by the EU rules), all-day events as dates. Text is
 * escaped and lines are folded at 75 octets.
 */
final class IcsWriter {

    static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);
    private static final String PRODUCT = "-//OpenTenancy//Calendar//EN";

    enum Method {
        /** A feed or a file to import: no method. */
        NONE,
        /** An event to add or update in the calendar (invitations without organizer). */
        PUBLISH,
        REQUEST,
        CANCEL
    }

    /** One event; {@code end} is exclusive for all-day events (the day after). */
    record Event(String uid, int sequence, Instant start, Instant end, LocalDate startDay, LocalDate endDay,
            String summary, String location, String description, String url, boolean cancelled,
            String organizerName, String organizerEmail, List<String> attendees) {

        static Event timed(String uid, int sequence, Instant start, Instant end, String summary, String location,
                String description, String url) {
            return new Event(uid, sequence, start, end, null, null, summary, location, description, url, false, null,
                    null, List.of());
        }

        static Event allDay(String uid, LocalDate day, String summary, String description, String url) {
            return new Event(uid, 0, null, null, day, day.plusDays(1), summary, null, description, url, false, null,
                    null, List.of());
        }

        Event withOrganizer(String name, String email, List<String> attendees, boolean cancelled) {
            return new Event(uid, sequence, start, end, startDay, endDay, summary, location, description, url,
                    cancelled, name, email, attendees);
        }

        @Override
        public String toString() {
            return "Event[uid=" + uid + ", redacted]";
        }
    }

    private IcsWriter() {
    }

    static String write(Method method, String calendarName, List<Event> events, Instant now) {
        StringBuilder ics = new StringBuilder();
        line(ics, "BEGIN:VCALENDAR");
        line(ics, "VERSION:2.0");
        line(ics, "PRODID:" + PRODUCT);
        line(ics, "CALSCALE:GREGORIAN");
        if (method != Method.NONE) {
            line(ics, "METHOD:" + method.name());
        }
        if (calendarName != null) {
            line(ics, "X-WR-CALNAME:" + escape(calendarName));
            line(ics, "X-WR-TIMEZONE:Europe/Berlin");
        }
        timezone(ics);
        for (Event e : events) {
            line(ics, "BEGIN:VEVENT");
            line(ics, "UID:" + e.uid());
            line(ics, "DTSTAMP:" + UTC.format(now));
            line(ics, "SEQUENCE:" + e.sequence());
            if (e.startDay() != null) {
                line(ics, "DTSTART;VALUE=DATE:" + DATE.format(e.startDay()));
                line(ics, "DTEND;VALUE=DATE:" + DATE.format(e.endDay()));
            } else {
                line(ics, "DTSTART;TZID=Europe/Berlin:" + LOCAL.format(e.start().atZone(BERLIN)));
                line(ics, "DTEND;TZID=Europe/Berlin:" + LOCAL.format(e.end().atZone(BERLIN)));
            }
            line(ics, "SUMMARY:" + escape(e.summary()));
            if (e.location() != null) {
                line(ics, "LOCATION:" + escape(e.location()));
            }
            if (e.description() != null) {
                line(ics, "DESCRIPTION:" + escape(e.description()));
            }
            if (e.url() != null) {
                line(ics, "URL:" + e.url());
            }
            if (e.organizerEmail() != null) {
                line(ics, "ORGANIZER;CN=" + quote(e.organizerName()) + ":mailto:" + e.organizerEmail());
            }
            for (String attendee : e.attendees()) {
                line(ics, "ATTENDEE;ROLE=REQ-PARTICIPANT;PARTSTAT=NEEDS-ACTION;RSVP=FALSE:mailto:" + attendee);
            }
            line(ics, "STATUS:" + (e.cancelled() ? "CANCELLED" : "CONFIRMED"));
            line(ics, "END:VEVENT");
        }
        line(ics, "END:VCALENDAR");
        return ics.toString();
    }

    /** Europe/Berlin: CET in winter, CEST from the last Sunday of March to the last Sunday of October. */
    private static void timezone(StringBuilder ics) {
        line(ics, "BEGIN:VTIMEZONE");
        line(ics, "TZID:Europe/Berlin");
        line(ics, "BEGIN:DAYLIGHT");
        line(ics, "TZOFFSETFROM:+0100");
        line(ics, "TZOFFSETTO:+0200");
        line(ics, "TZNAME:CEST");
        line(ics, "DTSTART:19700329T020000");
        line(ics, "RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU");
        line(ics, "END:DAYLIGHT");
        line(ics, "BEGIN:STANDARD");
        line(ics, "TZOFFSETFROM:+0200");
        line(ics, "TZOFFSETTO:+0100");
        line(ics, "TZNAME:CET");
        line(ics, "DTSTART:19701025T030000");
        line(ics, "RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=-1SU");
        line(ics, "END:STANDARD");
        line(ics, "END:VTIMEZONE");
    }

    /** Text values: backslash, semicolon, comma and line breaks escaped (RFC 5545 3.3.11). */
    static String escape(String text) {
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n")
                .replace("\n", "\\n");
    }

    private static String quote(String name) {
        return "\"" + (name == null ? "" : name.replace("\"", "'")) + "\"";
    }

    /** Appends a content line, folded at 75 octets without splitting a UTF-8 character (RFC 5545 3.1). */
    static void line(StringBuilder ics, String content) {
        int octets = 0;
        int limit = 75;
        for (int i = 0; i < content.length(); ) {
            int codePoint = content.codePointAt(i);
            int size = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
            if (octets + size > limit) {
                ics.append("\r\n ");
                octets = 1;
            }
            ics.appendCodePoint(codePoint);
            octets += size;
            i += Character.charCount(codePoint);
        }
        ics.append("\r\n");
    }
}
