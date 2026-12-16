package org.opentenancy.contacts;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The selection lists of the contact form, the picture types and the dispatch tags, editable per organization (decision 130). The lists steer only what the
 * form offers: values stored before stay valid.
 */
public enum SelectionList {

    /** The offered salutations, a subset of {@link Salutation} in the order shown. */
    SALUTATION(List.of("MR", "MS", "DIVERSE", "NONE")) {
        @Override
        boolean accepts(String entry) {
            return SALUTATIONS.contains(entry);
        }
    },
    /** Academic titles offered in the contact form. */
    ACADEMIC_TITLE(List.of("Dr.", "Prof.", "Prof. Dr.", "Dipl.-Ing.")) {
        @Override
        boolean accepts(String entry) {
            return TITLE.matcher(entry).matches();
        }
    },
    /** Countries shown first in country and nationality fields (ISO 3166-1 alpha-2); all others follow. */
    COUNTRY(List.of("DE", "AT", "CH")) {
        @Override
        boolean accepts(String entry) {
            return COUNTRY_CODES.contains(entry);
        }
    },
    /** Trades of service providers (requirement 045, decision 133). */
    TRADE(List.of("Sanitär/Heizung", "Elektro", "Dachdecker", "Maler", "Schlüsseldienst", "Garten", "Reinigung",
            "Hausmeister", "Schornsteinfeger", "Messdienst", "Aufzug", "Winterdienst", "Sonstiges")) {
        @Override
        boolean accepts(String entry) {
            return TRADE_NAME.matcher(entry).matches();
        }
    },
    /**
     * Picture types (requirement 049, decision 145): the built-in types (translated in the UI) and own types of the
     * organization (shown as entered).
     */
    PICTURE_TYPE(List.of("EXTERIOR", "INTERIOR", "FLOOR_PLAN", "CONDITION", "DAMAGE", "FITTINGS", "METER", "OTHER")) {
        @Override
        boolean accepts(String entry) {
            return TRADE_NAME.matcher(entry).matches();
        }
    },
    /** Tags of documents sent to the portals (requirement 092, decision 275); shown as entered. */
    DISPATCH_TAG(List.of("Information", "Abrechnung", "Vertrag", "Hausordnung", "Einladung", "Wartung",
            "Sonstiges")) {
        @Override
        boolean accepts(String entry) {
            return isTag(entry);
        }
    };

    /** Whether the text can be a tag of a dispatch: as a trade name, at most 50 characters. */
    public static boolean isTag(String entry) {
        return entry != null && TRADE_NAME.matcher(entry).matches();
    }

    /** At most this many entries per list. */
    public static final int MAX_ENTRIES = 50;

    /** All ISO 3166-1 alpha-2 country codes known to the JDK, sorted. */
    public static final List<String> COUNTRY_CODES = Arrays.stream(Locale.getISOCountries()).sorted().toList();

    private static final Set<String> SALUTATIONS = Arrays.stream(Salutation.values()).map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    /** Letters, digits, spaces and . - ( ), e.g. "Dr. med.", "Prof. Dr.-Ing.", "Dipl.-Kfm. (FH)". */
    private static final Pattern TITLE = Pattern.compile("[\\p{L}\\p{M}][\\p{L}\\p{M}0-9 .()\\-]{0,49}");

    /** Letters, digits, spaces and . - / & ( ), e.g. "Sanitär/Heizung", "Garten- & Landschaftsbau". */
    private static final Pattern TRADE_NAME = Pattern.compile("[\\p{L}\\p{M}][\\p{L}\\p{M}0-9 .()/&\\-]{0,49}");

    private final List<String> defaults;

    SelectionList(List<String> defaults) {
        this.defaults = defaults;
    }

    /** The entries of an organization that has not changed the list. */
    public List<String> defaults() {
        return defaults;
    }

    abstract boolean accepts(String entry);
}
