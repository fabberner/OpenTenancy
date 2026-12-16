package org.opentenancy.workbook;

import java.util.List;
import java.util.Locale;

/**
 * The sheets of the property workbook after the units (requirement 156, decision 410) with their columns in English
 * and German. A sheet is found by its English or German name; a column by its English or German title (case and
 * spaces ignored). The units sheet is the first sheet and uses the columns of the property import (requirement 096).
 */
enum WorkbookSheet {

    OWNERS("Owners", "Eigentümer", List.of(
            Column.of("PROPERTY", "Property", "Liegenschaft", true),
            Column.of("UNIT", "Unit", "Einheit", false),
            Column.of("SALUTATION", "Salutation", "Anrede", false),
            Column.of("FIRST_NAME", "First name", "Vorname", false),
            Column.of("LAST_NAME", "Last name", "Nachname", false),
            Column.of("COMPANY", "Company", "Firma", false),
            Column.of("EMAIL", "Email", "E-Mail", false),
            Column.of("PHONE", "Phone", "Telefon", false),
            Column.of("STREET", "Street", "Straße", false),
            Column.of("HOUSE_NUMBER", "House number", "Hausnummer", false),
            Column.of("ZIP_CODE", "Postal code", "PLZ", false),
            Column.of("CITY", "City", "Ort", false),
            Column.of("SHARE", "Share", "Anteil", false),
            Column.of("FROM", "Owner since", "Eigentümer seit", false))),
    TENANTS("Tenants", "Mieter", List.of(
            Column.of("SALUTATION", "Salutation", "Anrede", false),
            Column.of("FIRST_NAME", "First name", "Vorname", false),
            Column.of("LAST_NAME", "Last name", "Nachname", false),
            Column.of("COMPANY", "Company", "Firma", false),
            Column.of("EMAIL", "Email", "E-Mail", false),
            Column.of("PHONE", "Phone", "Telefon", false))),
    LEASES("Leases", "Mietverträge", List.of(
            Column.of("PROPERTY", "Property", "Liegenschaft", true),
            Column.of("UNITS", "Units", "Einheiten", true),
            Column.of("TENANTS", "Tenants", "Mieter", true),
            Column.of("START", "Start", "Beginn", true),
            Column.of("END", "End", "Ende", false),
            Column.of("BASE_RENT", "Base rent", "Kaltmiete", true),
            Column.of("UTILITIES", "Utility prepayment", "Nebenkosten-Vorauszahlung", false),
            Column.of("HEATING", "Heating prepayment", "Heizkosten-Vorauszahlung", false),
            Column.of("DEPOSIT", "Deposit", "Kaution", false),
            Column.of("NOTICE", "Notice period (months)", "Kündigungsfrist (Monate)", false),
            Column.of("PERSONS", "Persons", "Personen", false))),
    METERS("Meters", "Zähler", List.of(
            Column.of("PROPERTY", "Property", "Liegenschaft", true),
            Column.of("UNIT", "Unit", "Einheit", false),
            Column.of("NUMBER", "Meter number", "Zählernummer", true),
            Column.of("TYPE", "Type", "Art", true),
            Column.of("READING", "Last reading", "Letzter Stand", false),
            Column.of("READING_DATE", "Reading date", "Ablesedatum", false))),
    ACCOUNTS("Bank accounts", "Bankkonten", List.of(
            Column.of("PROPERTY", "Property", "Liegenschaft", true),
            Column.of("NAME", "Name", "Bezeichnung", false),
            Column.of("IBAN", "IBAN", "IBAN", true),
            Column.of("BIC", "BIC", "BIC", false)));

    /** A column: its key, its English and German title and whether a row needs it. */
    record Column(String key, String english, String german, boolean required) {

        static Column of(String key, String english, String german, boolean required) {
            return new Column(key, english, german, required);
        }

        String title(Locale locale) {
            return isGerman(locale) ? german : english;
        }

        boolean matches(String header) {
            String value = normalize(header);
            return value.equals(normalize(english)) || value.equals(normalize(german));
        }
    }

    private final String english;
    private final String german;
    private final List<Column> columns;

    WorkbookSheet(String english, String german, List<Column> columns) {
        this.english = english;
        this.german = german;
        this.columns = columns;
    }

    String title(Locale locale) {
        return isGerman(locale) ? german : english;
    }

    boolean matches(String sheetName) {
        String value = normalize(sheetName);
        return value.equals(normalize(english)) || value.equals(normalize(german));
    }

    List<Column> columns() {
        return columns;
    }

    static boolean isGerman(Locale locale) {
        return Locale.GERMAN.getLanguage().equals(locale.getLanguage());
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s._\\-()]", "");
    }
}
