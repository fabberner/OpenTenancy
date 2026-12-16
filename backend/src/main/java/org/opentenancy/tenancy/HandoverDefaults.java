package org.opentenancy.tenancy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The rooms and items a new handover protocol starts with (decision 65): rooms by unit type, each with walls, floor,
 * ceiling, windows, doors and fixtures. Protocols are written in German, like letters. Pure.
 */
final class HandoverDefaults {

    static final List<String> ITEMS = List.of("Wände", "Boden", "Decke", "Fenster", "Türen", "Einbauten");

    private HandoverDefaults() {
    }

    /** Rooms for the types of the leased units, without duplicates, in a natural order. */
    static List<String> rooms(List<String> unitTypes) {
        Set<String> rooms = new LinkedHashSet<>();
        for (String type : unitTypes) {
            rooms.addAll(switch (type) {
                case "APARTMENT" -> List.of("Flur", "Küche", "Bad", "Wohnzimmer", "Schlafzimmer", "Balkon",
                        "Keller");
                case "COMMERCIAL" -> List.of("Eingangsbereich", "Büro-/Verkaufsraum", "Nebenraum", "WC");
                case "PARKING_SPACE" -> List.of("Stellplatz");
                case "GARAGE" -> List.of("Garage");
                case "CELLAR" -> List.of("Keller");
                default -> List.of("Raum");
            });
        }
        return new ArrayList<>(rooms.isEmpty() ? List.of("Raum") : rooms);
    }
}
