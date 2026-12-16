package org.opentenancy.accounting;

/**
 * What a cost type is spent on (requirement 067, decision 226). Only operating and heating costs can be passed on to
 * tenants; the other groups are expenses of the landlord, used by the reports and the tax overview.
 */
public enum ExpenseGroup {
    OPERATING,
    HEATING,
    MAINTENANCE,
    MODERNIZATION,
    MANAGEMENT,
    INSURANCE,
    FINANCING,
    LEGAL,
    OTHER;

    /** Whether bills of the group can have an apportionable amount. */
    public boolean apportionable() {
        return this == OPERATING || this == HEATING;
    }

    /** The tax category a new cost type of the group gets. */
    TaxCategory defaultTaxCategory() {
        return switch (this) {
            case OPERATING, HEATING -> TaxCategory.OPERATING_COSTS;
            case MAINTENANCE -> TaxCategory.MAINTENANCE;
            case MODERNIZATION -> TaxCategory.DEPRECIABLE;
            case MANAGEMENT -> TaxCategory.MANAGEMENT;
            case INSURANCE -> TaxCategory.INSURANCE;
            case FINANCING -> TaxCategory.FINANCING_COSTS;
            case LEGAL, OTHER -> TaxCategory.OTHER;
        };
    }
}
