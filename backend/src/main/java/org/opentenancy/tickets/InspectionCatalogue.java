package org.opentenancy.tickets;

import java.util.List;

/**
 * Suggested inspections for buildings in Germany (requirement 175, decision 468): interval and legal basis as
 * suggestions, "not legal advice"; the names are translated in the UI by their key. An inspection made from an entry
 * is an ordinary inspection afterwards.
 */
final class InspectionCatalogue {

    /** Where the inspection usually belongs: a component type, or null for the property or a building. */
    record Entry(String key, int intervalMonths, String legalBasis, ComponentType componentType) {
    }

    static final List<Entry> ENTRIES = List.of(
            new Entry("SMOKE_ALARMS", 12, "DIN 14676", ComponentType.SMOKE_DETECTOR),
            new Entry("HEATING_MAINTENANCE", 12, "Herstellervorgaben, GEG § 60b", ComponentType.HEATING_SYSTEM),
            new Entry("CHIMNEY_SWEEP", 12, "KÜO, Feuerstättenbescheid", ComponentType.HEATING_SYSTEM),
            new Entry("ELEVATOR_MAIN", 24, "BetrSichV Anhang 2 Abschnitt 2", ComponentType.ELEVATOR),
            new Entry("ELEVATOR_INTERMEDIATE", 24, "BetrSichV Anhang 2 Abschnitt 2", ComponentType.ELEVATOR),
            new Entry("ELEVATOR_MAINTENANCE", 1, "Herstellervorgaben", ComponentType.ELEVATOR),
            new Entry("PLAYGROUND_VISUAL", 1, "DIN EN 1176-7", null),
            new Entry("PLAYGROUND_MAIN", 12, "DIN EN 1176-7", null),
            new Entry("TREES", 12, "FLL-Baumkontrollrichtlinie", null),
            new Entry("LEGIONELLA", 36, "TrinkwV § 31", null),
            new Entry("FIRE_EXTINGUISHERS", 24, "DIN 14406-4", ComponentType.OTHER),
            new Entry("BACKFLOW_PREVENTER", 6, "DIN EN 13564", ComponentType.OTHER),
            new Entry("ROOF_GUTTER", 12, null, null),
            new Entry("LIGHTNING_PROTECTION", 48, "DIN EN 62305-3", null),
            new Entry("GAS_PIPES", 144, "DVGW-TRGI (Empfehlung)", null),
            new Entry("SITE_INSPECTION", 6, null, null));

    private InspectionCatalogue() {
    }

    static boolean contains(String key) {
        return ENTRIES.stream().anyMatch(e -> e.key().equals(key));
    }
}
