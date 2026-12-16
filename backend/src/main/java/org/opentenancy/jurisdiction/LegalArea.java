package org.opentenancy.jurisdiction;

/** The legal areas with automatics in the application (inventory in requirements/phase-11.md). */
public enum LegalArea {
    /** Due date of the rent and the house money (§ 556b BGB, working days). */
    RENT_DUE,
    /** Deposit limit and instalments (§ 551 BGB). */
    DEPOSIT,
    /** Rent increases: comparative, index and stepped rent, capping limit (§§ 557a, 557b, 558, 558b BGB). */
    RENT_INCREASE,
    /** Utility statements: deadline, exclusion of arrears (§ 556 (3) BGB), § 35a EStG section. */
    UTILITY_STATEMENT,
    /** Heating costs (HeizkostenV) and the CO₂ cost split (CO2KostAufG). */
    HEATING_COSTS,
    /** Dunning: arrears relevant for termination (§§ 543, 569 BGB). */
    DUNNING,
    /** Sublease permissions (§§ 540, 553 BGB). */
    SUBLEASE,
    /** Landlord confirmation for the registration office (§ 19 BMG). */
    REGISTRATION,
    /** Sale: change of landlord (§ 566 BGB), deposit (§ 566a), pre-emption right (§ 577), WEG consent (§ 12 WEG). */
    SALE,
    /** Subsidized housing: housing entitlement certificate (WBS) and binding. */
    SUBSIDY,
    /** Condominium law (WEG): invitation period, statements and asset report. */
    CONDOMINIUM,
    /** Income tax on letting: tax overview, depreciation, § 82b EStDV (requirement 071). */
    TAX
}
