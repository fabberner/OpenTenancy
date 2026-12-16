package org.opentenancy.jurisdiction;

import java.util.Locale;

/** The legal system of a property, from the country of its address (decision 195). */
public enum Jurisdiction {
    /** Germany: all legal rules of the application. */
    DE,
    /** Austria: framework, no legal automatics yet. */
    AT,
    /** Switzerland: framework, no legal automatics yet. */
    CH,
    /** Any other country: like the framework (decision 196). */
    OTHER;

    /** The jurisdiction of an ISO 3166-1 alpha-2 country code; unknown or empty codes are {@link #OTHER}. */
    public static Jurisdiction of(String countryCode) {
        if (countryCode == null) {
            return OTHER;
        }
        return switch (countryCode.strip().toUpperCase(Locale.ROOT)) {
            case "DE" -> DE;
            case "AT" -> AT;
            case "CH" -> CH;
            default -> OTHER;
        };
    }

    /** Whether the application implements the rules of this legal area here; only Germany so far. */
    public boolean covers(LegalArea area) {
        return this == DE;
    }

    /** The legal areas whose automatics are switched off here, for the warnings of the frontend. */
    public java.util.List<LegalArea> uncovered() {
        return java.util.Arrays.stream(LegalArea.values()).filter(a -> !covers(a)).toList();
    }

    /** Refuses a function whose legal rules are not implemented here: 409 {@code LEGAL_AREA_NOT_COVERED}. */
    public void require(LegalArea area) {
        if (!covers(area)) {
            throw new LegalAreaNotCoveredException(this, area);
        }
    }
}
