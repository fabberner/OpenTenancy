package org.opentenancy.accounting;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Writes the DATEV format files (requirement 024, version 700): line 1 the header, line 2 the column names, then one
 * line per record with every column; semicolon-separated, Windows-1252, CRLF; texts in double quotes (inner quotes
 * doubled), numbers and dates without quotes, amounts with decimal comma. The column lists are in
 * {@code resources/datev}.
 */
final class DatevWriter {

    static final Charset ENCODING = Charset.forName("windows-1252");
    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter CREATED = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter DOCUMENT_DATE = DateTimeFormatter.ofPattern("ddMM");
    private static final List<String> BOOKING_COLUMNS = columns("buchungsstapel-columns.txt");
    private static final List<String> CONTACT_COLUMNS = columns("debitoren-kreditoren-columns.txt");

    private DatevWriter() {
    }

    /** Header data of a DATEV client. */
    record Client(int consultantNumber, int clientNumber, String chartOfAccounts, int accountLength,
            LocalDate fiscalYearStart) {
    }

    /** One posting with resolved account numbers. */
    record Booking(BigDecimal amount, long debit, long credit, LocalDate date, String document, String text) {
    }

    /** A debtor or creditor; names and address are personal data. */
    record Contact(long account, Kind kind, String companyName, String lastName, String firstName, String name,
            String shortName, String street, String zipCode, String city, String countryCode) {

        enum Kind {
            /** "Adressatentyp" 0: no information (e.g. the tenants of a lease). */
            UNSPECIFIED,
            /** 1: natural person. */
            PERSON,
            /** 2: company. */
            COMPANY
        }

        @Override
        public String toString() {
            return "Contact[account=" + account + ", redacted]";
        }
    }

    static byte[] bookings(Client client, LocalDate from, LocalDate to, String description, LocalDateTime createdAt,
            List<Booking> bookings) {
        StringBuilder out = new StringBuilder();
        line(out, header(client, 21, "Buchungsstapel", 13, createdAt, from, to, description));
        line(out, BOOKING_COLUMNS.toArray());
        for (Booking b : bookings) {
            Object[] row = new Object[BOOKING_COLUMNS.size()];
            row[0] = new Amount(b.amount());
            row[1] = "S";
            row[2] = "EUR";
            row[6] = b.debit();
            row[7] = b.credit();
            row[9] = new Raw(DOCUMENT_DATE.format(b.date()));
            row[10] = b.document();
            row[13] = b.text();
            line(out, row);
        }
        return out.toString().getBytes(ENCODING);
    }

    static byte[] contacts(Client client, LocalDateTime createdAt, List<Contact> contacts) {
        StringBuilder out = new StringBuilder();
        line(out, header(client, 16, "Debitoren/Kreditoren", 5, createdAt, null, null, null));
        line(out, CONTACT_COLUMNS.toArray());
        for (Contact c : contacts) {
            Object[] row = new Object[CONTACT_COLUMNS.size()];
            row[0] = c.account();
            switch (c.kind()) {
                case COMPANY -> row[1] = limit(c.companyName(), 50);
                case PERSON -> {
                    row[3] = limit(c.lastName(), 30);
                    row[4] = limit(c.firstName(), 30);
                }
                case UNSPECIFIED -> row[5] = limit(c.name(), 50);
            }
            row[6] = Integer.toString(c.kind().ordinal());
            row[7] = limit(c.shortName(), 15);
            row[15] = limit(c.street(), 36);
            row[17] = limit(c.zipCode(), 10);
            row[18] = limit(c.city(), 30);
            row[19] = c.street() == null ? null : (c.countryCode() == null ? "DE" : c.countryCode());
            line(out, row);
        }
        return out.toString().getBytes(ENCODING);
    }

    /** The 31 fields of the header line. */
    private static Object[] header(Client client, int category, String format, int formatVersion,
            LocalDateTime createdAt, LocalDate from, LocalDate to, String description) {
        Object[] h = new Object[31];
        h[0] = "EXTF";
        h[1] = 700;
        h[2] = category;
        h[3] = format;
        h[4] = formatVersion;
        h[5] = new Raw(CREATED.format(createdAt));
        h[10] = client.consultantNumber();
        h[11] = client.clientNumber();
        h[12] = new Raw(DAY.format(client.fiscalYearStart()));
        h[13] = client.accountLength();
        if (from != null) {
            h[14] = new Raw(DAY.format(from));
            h[15] = new Raw(DAY.format(to));
            h[16] = limit(description, 30);
            // Buchungstyp 1 = financial accounting; Rechnungslegungszweck 0; Festschreibung 0 = not locked.
            h[18] = 1;
            h[19] = 0;
            h[20] = 0;
            h[21] = "EUR";
        }
        h[26] = client.chartOfAccounts().substring(3);
        return h;
    }

    /** A number or date written as is. */
    private record Raw(String value) {
    }

    /** An amount with two decimals and decimal comma. */
    private record Amount(BigDecimal value) {
    }

    private static void line(StringBuilder out, Object[] values) {
        String[] cells = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            cells[i] = cell(values[i]);
        }
        out.append(String.join(";", cells)).append(CRLF);
    }

    private static String cell(Object value) {
        return switch (value) {
            case null -> "";
            case String s when s.isEmpty() -> "";
            case String s -> text(s);
            case Amount(BigDecimal amount) ->
                    amount.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
            case Raw(String raw) -> raw;
            default -> value.toString();
        };
    }

    private static String text(String value) {
        // Characters outside Windows-1252 become a space instead of "?".
        StringBuilder safe = new StringBuilder();
        value.codePoints().forEach(cp -> safe.append(ENCODING.newEncoder().canEncode(Character.toString(cp))
                ? Character.toString(cp) : " "));
        String text = safe.toString().replace("\r", " ").replace("\n", " ");
        // CSV injection (OWASP, requirement 089): the file may be opened in a spreadsheet; texts from bank statements
        // or names that start like a formula get a leading apostrophe, as in the other exports.
        if (!text.isEmpty() && "=+-@\t".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private static List<String> columns(String file) {
        try (InputStream in = DatevWriter.class.getResourceAsStream("/datev/" + file)) {
            if (in == null) {
                throw new IllegalStateException("Missing column list " + file);
            }
            List<String> columns = new ArrayList<>();
            Arrays.stream(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R"))
                    .filter(l -> !l.isBlank() && !l.startsWith("#"))
                    .forEach(columns::add);
            return List.copyOf(columns);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static int bookingColumnCount() {
        return BOOKING_COLUMNS.size();
    }

    static int contactColumnCount() {
        return CONTACT_COLUMNS.size();
    }
}
