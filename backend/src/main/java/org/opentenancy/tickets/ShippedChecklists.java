package org.opentenancy.tickets;

import java.util.List;

/**
 * The checklist shipped with the application (requirement 179, decision 494): "General inspection" in German and
 * English with the usual points of a walk-through; organizations copy and change it, the shipped one can be reset.
 */
final class ShippedChecklists {

    /** A point of a checklist with an optional hint what to look for. */
    record Point(String text, String hint) {
    }

    record Section(String title, List<Point> points) {
    }

    record Shipped(String key, String language, String name, List<Section> sections) {
    }

    static final String GENERAL = "GENERAL_INSPECTION";

    private static Point p(String text) {
        return new Point(text, null);
    }

    private static Point p(String text, String hint) {
        return new Point(text, hint);
    }

    static final Shipped GERMAN = new Shipped(GENERAL, "de", "Allgemeine Objektbegehung", List.of(
            new Section("Treppenhaus", List.of(
                    p("Treppen und Handläufe", "fest, ohne Stolperstellen"),
                    p("Bodenbeläge", "Risse, lose Fliesen, Stolperkanten"),
                    p("Wände und Decken", "Feuchtigkeit, Schimmel, Risse, Schmierereien"),
                    p("Fenster im Treppenhaus", "schließen dicht, Glas unbeschädigt"),
                    p("Briefkastenanlage und Klingeltableau", "beschriftet, unbeschädigt"),
                    p("Sauberkeit", "Reinigung nach Plan erledigt"))),
            new Section("Beleuchtung", List.of(
                    p("Treppenhausbeleuchtung", "alle Leuchten, Zeitschaltung"),
                    p("Außenbeleuchtung und Hausnummer"),
                    p("Kellerbeleuchtung"),
                    p("Notbeleuchtung", "soweit vorhanden"))),
            new Section("Türen und Schlösser", List.of(
                    p("Hauseingangstür", "schließt selbsttätig, Türschließer, Schloss"),
                    p("Kellertüren und Bodentüren", "verschlossen, unbeschädigt"),
                    p("Gegensprechanlage und Türöffner"))),
            new Section("Keller", List.of(
                    p("Feuchtigkeit und Gerüche"),
                    p("Abwasser und Rückstauklappe", "Kontrolle der Rückstausicherung"),
                    p("Heizungsraum", "frei zugänglich, keine Lagerung"),
                    p("Zählerplätze", "zugänglich, Zähler ablesbar"),
                    p("Abgestellte Gegenstände", "keine Lagerung in Fluren"))),
            new Section("Dach und Dachrinne", List.of(
                    p("Dacheindeckung", "von unten sichtbar: lose oder fehlende Ziegel"),
                    p("Dachrinnen und Fallrohre", "frei, dicht, fest"),
                    p("Schornstein und Dachaufbauten"))),
            new Section("Außenanlagen", List.of(
                    p("Wege und Zufahrten", "Stolperstellen, Schäden"),
                    p("Bäume und Sträucher", "abgestorbene Äste, Rückschnitt"),
                    p("Fassade", "Risse, Putzschäden, Schmierereien"),
                    p("Stellplätze und Garagen"),
                    p("Winterdienst", "im Winter: geräumt und gestreut"))),
            new Section("Spielplatz", List.of(
                    p("Spielgeräte", "Sichtkontrolle: Schäden, scharfe Kanten, lose Teile"),
                    p("Fallschutz und Sand", "Verunreinigung, Glasscherben"),
                    p("Einfriedung und Tore"))),
            new Section("Müllplatz", List.of(
                    p("Mülltonnen", "Anzahl, Zustand, Trennung"),
                    p("Sauberkeit des Müllplatzes"),
                    p("Sperrmüll", "abgestellter Sperrmüll"))),
            new Section("Brandschutz und Fluchtwege", List.of(
                    p("Fluchtwege frei", "keine Gegenstände im Treppenhaus"),
                    p("Feuerlöscher", "vorhanden, Prüfplakette gültig"),
                    p("Brandschutztüren", "schließen selbsttätig, nicht verkeilt"),
                    p("Rauchabzug", "soweit vorhanden"),
                    p("Hinweisschilder", "Fluchtweg- und Notrufschilder")))));

    static final Shipped ENGLISH = new Shipped(GENERAL, "en", "General site inspection", List.of(
            new Section("Stairwell", List.of(
                    p("Stairs and handrails", "firm, no tripping hazards"),
                    p("Floor coverings", "cracks, loose tiles, edges"),
                    p("Walls and ceilings", "damp, mould, cracks, graffiti"),
                    p("Stairwell windows", "close tightly, glass undamaged"),
                    p("Letterboxes and bell panel", "labelled, undamaged"),
                    p("Cleanliness", "cleaning done as planned"))),
            new Section("Lighting", List.of(
                    p("Stairwell lighting", "all lights, timer"),
                    p("Outdoor lighting and house number"),
                    p("Cellar lighting"),
                    p("Emergency lighting", "if present"))),
            new Section("Doors and locks", List.of(
                    p("Front door", "closes by itself, door closer, lock"),
                    p("Cellar and attic doors", "locked, undamaged"),
                    p("Intercom and door opener"))),
            new Section("Cellar", List.of(
                    p("Damp and smells"),
                    p("Drains and backflow preventer", "check the backflow protection"),
                    p("Boiler room", "accessible, nothing stored"),
                    p("Meter places", "accessible, meters readable"),
                    p("Items left behind", "nothing stored in corridors"))),
            new Section("Roof and gutter", List.of(
                    p("Roof covering", "visible from below: loose or missing tiles"),
                    p("Gutters and downpipes", "clear, tight, firm"),
                    p("Chimney and roof structures"))),
            new Section("Outdoor area", List.of(
                    p("Paths and driveways", "tripping hazards, damage"),
                    p("Trees and shrubs", "dead branches, pruning"),
                    p("Facade", "cracks, plaster damage, graffiti"),
                    p("Parking spaces and garages"),
                    p("Winter service", "in winter: cleared and gritted"))),
            new Section("Playground", List.of(
                    p("Play equipment", "visual check: damage, sharp edges, loose parts"),
                    p("Impact protection and sand", "dirt, broken glass"),
                    p("Fence and gates"))),
            new Section("Waste area", List.of(
                    p("Bins", "number, condition, separation"),
                    p("Cleanliness of the waste area"),
                    p("Bulky waste", "bulky waste left behind"))),
            new Section("Fire protection and escape routes", List.of(
                    p("Escape routes clear", "nothing in the stairwell"),
                    p("Fire extinguishers", "present, inspection label valid"),
                    p("Fire doors", "close by themselves, not wedged open"),
                    p("Smoke vent", "if present"),
                    p("Signs", "escape route and emergency signs")))));

    static final List<Shipped> ALL = List.of(GERMAN, ENGLISH);

    private ShippedChecklists() {
    }

    static Shipped of(String key, String language) {
        return ALL.stream().filter(s -> s.key().equals(key) && s.language().equals(language)).findFirst()
                .orElseThrow();
    }
}
