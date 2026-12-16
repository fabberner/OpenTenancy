package org.opentenancy.property;

/** Kind of unit (requirement 002). */
public enum UnitType {
    APARTMENT,
    COMMERCIAL,
    PARKING_SPACE,
    GARAGE,
    CELLAR,
    OTHER;

    /** Area is required, e.g. for the allocation of utility costs by area. */
    boolean requiresArea() {
        return this == APARTMENT || this == COMMERCIAL;
    }

    /** Rooms, bathrooms, balconies, floors, garden, kitchen and renovation year apply. */
    boolean hasLivingDetails() {
        return this == APARTMENT || this == COMMERCIAL;
    }

    /** Subsidized housing (Sozialbindung) applies to apartments only. */
    boolean canBeSubsidized() {
        return this == APARTMENT;
    }
}
