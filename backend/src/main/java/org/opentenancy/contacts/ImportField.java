package org.opentenancy.contacts;

import java.util.List;
import java.util.Locale;

/**
 * Columns of the contact import and export (requirement 045). The header names in English and German are used for
 * the export and to propose the mapping of an imported file.
 */
public enum ImportField {
    KIND("Kind", "Art", "Typ", "Type"),
    SALUTATION("Salutation", "Anrede"),
    ACADEMIC_TITLE("Title", "Titel", "Academic title"),
    FIRST_NAME("First name", "Vorname", "Firstname", "Given name"),
    LAST_NAME("Last name", "Nachname", "Name", "Lastname", "Surname", "Familienname"),
    COMPANY_NAME("Company", "Firma", "Company name", "Firmenname", "Unternehmen"),
    EMAIL("Email", "E-Mail", "E-Mail-Adresse", "Email address", "Mail"),
    PHONE_LANDLINE("Phone", "Telefon", "Festnetz", "Landline", "Phone landline", "Tel."),
    PHONE_MOBILE("Mobile", "Mobil", "Handy", "Mobiltelefon", "Mobile phone"),
    STREET("Street", "Straße", "Strasse"),
    HOUSE_NUMBER("House number", "Hausnummer", "Hausnr.", "Nr."),
    ZIP_CODE("Postal code", "PLZ", "Postleitzahl", "Zip", "Zip code"),
    CITY("City", "Ort", "Stadt", "Wohnort"),
    COUNTRY("Country", "Land"),
    DATE_OF_BIRTH("Date of birth", "Geburtsdatum", "Birthday", "Geburtstag"),
    NATIONALITY("Nationality", "Staatsangehörigkeit", "Nationalität"),
    DESCRIPTION("Note", "Notiz", "Description", "Beschreibung", "Bemerkung"),
    SERVICE_PROVIDER("Service provider", "Dienstleister"),
    TRADE("Trade", "Gewerk"),
    CORRESPONDENCE_LANGUAGE("Correspondence language", "Korrespondenzsprache", "Language", "Sprache");

    /** Fields with personal details, exported only on request and with permission (decision 135). */
    static final List<ImportField> SENSITIVE = List.of(DATE_OF_BIRTH, NATIONALITY);

    private final List<String> headers;

    ImportField(String... headers) {
        this.headers = List.of(headers);
    }

    /** The column title of an export: the first English or German name. */
    String header(Locale language) {
        return headers.get(Locale.GERMAN.getLanguage().equals(language.getLanguage()) ? 1 : 0);
    }

    /** Whether a column title of an imported file names this field (case, spaces and dots ignored). */
    boolean matches(String header) {
        String normalized = normalize(header);
        return headers.stream().anyMatch(h -> normalize(h).equals(normalized));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s._\\-]", "");
    }
}
