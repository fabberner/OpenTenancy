package org.opentenancy.accounting;

/** How the costs of a cost type are distributed over the units (decision 36). */
public enum AllocationKey {
    AREA,
    PERSONS,
    UNITS,
    CONSUMPTION,
    CO_OWNERSHIP_SHARE,
    DIRECT,
    /** Calculated per HeizkostenV from the heating setup of the property (requirement 028). */
    HEATING_COSTS,
    /** Two or three keys with percentages (requirement 074, decision 243); only for allocation rules. */
    MIXED
}
