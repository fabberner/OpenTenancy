package org.opentenancy.accounting;

/**
 * Which units of a property take part in a cost type (decision 37): apartments and commercial units, only one of
 * them, or chosen units (also parking spaces, garages, cellars).
 */
public enum UnitScope {
    ALL,
    RESIDENTIAL,
    COMMERCIAL,
    SELECTED
}
