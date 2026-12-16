package org.opentenancy.tenancy;

/**
 * The clauses of the German lease contract template that depend on a choice or on the lease (requirement 065,
 * decision 211). The template shows a clause when its key is in the {@code clauses} variable.
 */
enum LeaseContractClause {
    /** Fixed term with a reason (§ 575 BGB): only with an end date; required then. */
    FIXED_TERM(false),
    /** Mutual waiver of ordinary termination for at most four years: only without an end date. */
    TERMINATION_WAIVER(true),
    /** Index rent (§ 557b BGB): from the rent type. */
    INDEX_RENT(false),
    /** Stepped rent (§ 557a BGB): from the rent type, with the steps of the rent terms. */
    STEPPED_RENT(false),
    /** Cosmetic repairs by the tenant: only offered for a flat handed over renovated (BGH VIII ZR 185/14). */
    COSMETIC_REPAIRS(true),
    /** Small repairs with the organization's limits. */
    SMALL_REPAIRS(true),
    /** Pets: small animals allowed, others need permission. */
    PETS(true),
    /** Use of the garden. */
    GARDEN(true),
    /** The house rules are part of the contract. */
    HOUSE_RULES(true),
    /** Satellite dish and cable connection. */
    SATELLITE(true);

    private final boolean optional;

    LeaseContractClause(boolean optional) {
        this.optional = optional;
    }

    /** Chosen by the user in the wizard; the others follow from the lease. */
    boolean optional() {
        return optional;
    }

    /** Reasons for a fixed term (§ 575 (1) BGB). */
    enum FixedTermReason {
        OWN_USE,
        MODERNIZATION,
        STAFF
    }

    /** The condition of the flat at the handover (decision 212). */
    enum ConditionState {
        RENOVATED,
        PARTLY_RENOVATED,
        NOT_RENOVATED
    }
}
