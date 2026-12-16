package org.opentenancy.documents;

/** Kind of document (domain model, DocumentCategory); display texts come from i18n. */
public enum DocumentCategory {
    BILL,
    PICTURE,
    PLAN,
    CONTRACT,
    LETTER,
    STATEMENT,
    OTHER,
    /** Housing entitlement certificate (Wohnberechtigungsschein, WBS) of a contact, with details (decision 139). */
    HOUSING_ENTITLEMENT,
    /** Certificates, e.g. landlord confirmation (§ 19 BMG) or rent arrears clearance. */
    CERTIFICATE,
    /** Energy certificate of a building (§ 80 GEG); renewal reminder (decision 138). */
    ENERGY_CERTIFICATE,
    /** Insurance policy; renewal reminder (decision 138). */
    INSURANCE,
    /** Protocols: handover protocols, minutes of owners' meetings (decision 137). */
    PROTOCOL,
    /** Proof of a change requested in the portal, e.g. a marriage certificate for a name change (requirement 061). */
    PROOF,
    /** Confirmations issued by the management, e.g. the landlord confirmation under § 19 BMG (requirement 061). */
    CONFIRMATION,
    /** House rules of a property, an attachment of lease contracts (requirement 065, decision 218). */
    HOUSE_RULES,
    /** Emails recorded as notes (`.eml` originals and their attachments, requirement 093). */
    CORRESPONDENCE
}
