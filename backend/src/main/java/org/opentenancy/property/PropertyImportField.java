package org.opentenancy.property;

import java.util.List;
import java.util.Locale;

/**
 * Columns of the property import (requirement 096, decisions 271 and 282): one row per unit with the data of its
 * property, building and unit. The first two names are the English and German column titles of the template; all
 * names are accepted when a file's columns are mapped.
 */
public enum PropertyImportField {
    PROPERTY_NAME(Level.PROPERTY, "Property", "Liegenschaft", "Objekt", "Property name", "Objektname",
            "Liegenschaftsname"),
    STREET(Level.PROPERTY, "Street", "Straße", "Strasse"),
    HOUSE_NUMBER(Level.PROPERTY, "House number", "Hausnummer", "Hausnr.", "Nr."),
    ZIP_CODE(Level.PROPERTY, "Postal code", "PLZ", "Postleitzahl", "Zip", "Zip code"),
    CITY(Level.PROPERTY, "City", "Ort", "Stadt"),
    COUNTRY(Level.PROPERTY, "Country", "Land"),
    PROPERTY_DESCRIPTION(Level.PROPERTY, "Property description", "Beschreibung Liegenschaft"),
    BUILDING_NAME(Level.BUILDING, "Building", "Gebäude", "Haus", "Building name", "Gebäudename"),
    BUILDING_STREET(Level.BUILDING, "Building street", "Straße Gebäude"),
    BUILDING_HOUSE_NUMBER(Level.BUILDING, "Building house number", "Hausnummer Gebäude"),
    BUILDING_ZIP_CODE(Level.BUILDING, "Building postal code", "PLZ Gebäude"),
    BUILDING_CITY(Level.BUILDING, "Building city", "Ort Gebäude"),
    YEAR_OF_CONSTRUCTION(Level.BUILDING, "Year of construction", "Baujahr"),
    HISTORIC_PRESERVATION(Level.BUILDING, "Listed building", "Denkmalschutz"),
    RESIDENTIAL_AREA(Level.BUILDING, "Residential area", "Wohnfläche Gebäude"),
    COMMERCIAL_AREA(Level.BUILDING, "Commercial area", "Gewerbefläche Gebäude"),
    BUILDING_FLOORS(Level.BUILDING, "Floors of the building", "Geschosse"),
    UNIT_NAME(Level.UNIT, "Unit", "Einheit", "Wohnung", "Unit name", "Bezeichnung", "Mietobjekt", "WE"),
    UNIT_TYPE(Level.UNIT, "Type", "Art", "Typ", "Unit type", "Nutzungsart"),
    FLOOR(Level.UNIT, "Floor", "Lage", "Etage", "Stockwerk"),
    AREA(Level.UNIT, "Area", "Fläche", "Wohnfläche", "Living area", "Area (m²)", "Fläche (m²)"),
    HEATED_AREA(Level.UNIT, "Heated area", "Beheizte Fläche"),
    ROOMS(Level.UNIT, "Rooms", "Zimmer", "Räume", "Number of rooms"),
    BATHROOMS(Level.UNIT, "Bathrooms", "Bäder", "Badezimmer"),
    BALCONIES(Level.UNIT, "Balconies", "Balkone"),
    UNIT_FLOORS(Level.UNIT, "Floors of the unit", "Ebenen"),
    GARDEN(Level.UNIT, "Garden", "Garten"),
    KITCHEN_ROOM(Level.UNIT, "Kitchen room", "Küche"),
    BUILT_IN_KITCHEN(Level.UNIT, "Built-in kitchen", "Einbauküche", "EBK"),
    YEAR_OF_LAST_RENOVATION(Level.UNIT, "Last renovation", "Letzte Renovierung", "Renovierung"),
    SUBSIDIZED_HOUSING(Level.UNIT, "Subsidized housing", "Geförderter Wohnraum", "Gefördert"),
    SUBSIDY_BINDING_UNTIL(Level.UNIT, "Binding until", "Bindung bis"),
    UNIT_DESCRIPTION(Level.UNIT, "Unit description", "Beschreibung Einheit", "Beschreibung");

    /** What a column describes. */
    enum Level {
        PROPERTY,
        BUILDING,
        UNIT
    }

    /** Columns a file must have. */
    static final List<PropertyImportField> REQUIRED = List.of(PROPERTY_NAME, UNIT_NAME, UNIT_TYPE);

    private final Level level;
    private final List<String> headers;

    PropertyImportField(Level level, String... headers) {
        this.level = level;
        this.headers = List.of(headers);
    }

    Level level() {
        return level;
    }

    /** The column title of the template: the English or German name. */
    String header(Locale language) {
        return headers.get(Locale.GERMAN.getLanguage().equals(language.getLanguage()) ? 1 : 0);
    }

    /** Whether a column title of a file names this field (case, spaces, dots and dashes ignored). */
    boolean matches(String header) {
        String normalized = normalize(header);
        return headers.stream().anyMatch(h -> normalize(h).equals(normalized));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s._\\-()²]", "");
    }
}
