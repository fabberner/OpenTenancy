package org.opentenancy.communication;

/**
 * What a template is written for; decides the recipient and the available placeholders (requirement 019).
 */
public enum TemplateCategory {
    /** To the tenants of a lease. */
    TENANT,
    /** To a contact. */
    CONTACT,
    /** Order to a contractor (contact) for a ticket. */
    CONTRACTOR,
    /** Rent increase declaration to the tenants of a lease (decision 33). */
    RENT_INCREASE,
    /** To the tenants of a lease or a contact, with the common placeholders only. */
    GENERAL,
    /** Permission or refusal of the landlord to the tenants of a lease, e.g. sublease (requirement 061). */
    PERMISSION,
    /** To the tenants of a lease about a sale of their dwelling, e.g. the change of landlord (requirement 063). */
    SALE,
    /** To a contact about a sale, e.g. the administrator's consent (§ 12 WEG, requirement 063). */
    SALE_CONSENT,
    /** Deposit settlement and release of the retention (requirement 072). */
    DEPOSIT,
    /** Circular to all tenants of a property and stairwell notice: no recipient placeholders (requirement 178). */
    CIRCULAR;

    boolean forLease() {
        return this == TENANT || this == RENT_INCREASE || this == GENERAL || this == PERMISSION || this == SALE
                || this == DEPOSIT;
    }

    boolean forContact() {
        return this == CONTACT || this == CONTRACTOR || this == GENERAL || this == SALE_CONSENT;
    }
}
