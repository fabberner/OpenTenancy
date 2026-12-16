package org.opentenancy.communication;

/** What a document sent for confirmation is (requirement 185, decision 531); the kind sets the text confirmed. */
public enum ConfirmationKind {
    /** A completed handover protocol of the lease. */
    HANDOVER,
    /** A key receipt of the lease or contact. */
    KEY_RECEIPT,
    /** The house rules of the lease's property, acknowledged by the tenants. */
    HOUSE_RULES,
    /** Consent to a comparative rent increase (§ 558b BGB); the subject is the increase. */
    RENT_INCREASE,
    /** A SEPA direct debit mandate given online (decision 535); the subject is the pending mandate. */
    SEPA_MANDATE,
    /** Any PDF document of the lease or contact, acknowledged as received. */
    DOCUMENT
}
