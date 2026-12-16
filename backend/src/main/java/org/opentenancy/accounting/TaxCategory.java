package org.opentenancy.accounting;

/**
 * Where the costs of a cost type appear in the tax overview (requirement 071, decision 237), named after the
 * "Werbungskosten" of the form "Anlage V".
 */
public enum TaxCategory {
    /** Operating costs paid by the landlord (passed on or not). */
    OPERATING_COSTS,
    /** Grundsteuer. */
    PROPERTY_TAX,
    /** Erhaltungsaufwand: deductible at once or spread over 2–5 years. */
    MAINTENANCE,
    /** Herstellungskosten: not deductible at once, part of the depreciation basis. */
    DEPRECIABLE,
    /** Verwaltungskosten. */
    MANAGEMENT,
    /** Geldbeschaffungs- und Kontoführungskosten. */
    FINANCING_COSTS,
    /** Versicherungen. */
    INSURANCE,
    /** Sonstige Werbungskosten. */
    OTHER
}
