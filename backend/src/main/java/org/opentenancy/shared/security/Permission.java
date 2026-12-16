package org.opentenancy.shared.security;

/**
 * What a user may do (ADR-016). Roles are mapped to permissions in one place
 * ({@code organization.RolePermissions}); code checks permissions, never roles. The authentication carries each
 * permission as authority with the same name.
 */
public enum Permission {

    /** Properties, units, owners, contacts, meters, components, leases, tickets, protocols, documents. */
    MASTER_DATA_WRITE,

    /** Declare rent increases and record the tenant's consent or refusal. */
    LEASE_APPROVE,

    /** Charges, payments, bank statement imports, bills, dunning proposals. */
    ACCOUNTING_WRITE,

    /** Approve dunning notices, finalize, send and correct utility statements, accept new prepayments. */
    ACCOUNTING_APPROVE,

    /** Create and calculate utility statement runs and write their letters. */
    STATEMENT_PREPARE,

    /** Meter readings. */
    METER_READING_WRITE,

    /** Tasks. */
    TASK_WRITE,

    /** Write and send letters and emails. */
    LETTER_WRITE,

    /** Letter templates. */
    TEMPLATE_WRITE,

    /** Letter layout, image library and document templates (requirements 055, 056; decision 152). */
    TEMPLATE_DESIGN,

    /** Own bank accounts and dunning settings. */
    ACCOUNTING_SETTINGS,

    /** Sensitive personal data such as ID card numbers and contact documents. */
    PERSONAL_DATA_READ,

    /** DATEV clients, account mapping and export (requirement 024). */
    DATEV_EXPORT,

    /** The audit log and the history of records (requirement 025). */
    AUDIT_READ,

    /** Undo a single change of master data from the history (requirement 124, decision 364): administrators only. */
    AUDIT_UNDO,

    /**
     * Start, stop and retry bulk runs (requirement 026); each kind needs the permission of its single action as well.
     */
    BULK_EXECUTE,

    /** Invite contacts to the portal, create access codes and share documents with the portal (requirement 027). */
    PORTAL_INVITE,

    /** Deactivate portal accounts (requirement 027). */
    PORTAL_ADMIN,

    /** WEG community, shares, budgets, meetings and resolutions (requirements 029–031). */
    CONDOMINIUM_WRITE,

    /** Organization settings. */
    ORGANIZATION_ADMIN,

    /** Users, roles and invitations. */
    USER_ADMIN,

    /** The backup and system status of a self-hosted installation (requirement 083, decision 253). */
    INSTALLATION_STATUS_READ,

    /** Selection lists of the contact form: salutations, academic titles, frequent countries (decision 130). */
    SELECTION_LISTS_WRITE,

    /** Import contacts from CSV or Excel (requirement 045). */
    CONTACT_IMPORT,

    /** Export the contact list as CSV or Excel; sensitive fields additionally need PERSONAL_DATA_READ. */
    CONTACT_EXPORT,

    /** Confirm the end of a subsidy binding or its extension (requirement 048). */
    SUBSIDY_CONFIRM,

    /** Decide requests from the portal and approve meter readings of tenants (requirement 059, decision 171). */
    REQUEST_DECIDE,

    /** Decide requests that are declarations of the landlord with legal effect, e.g. sublease (decision 171). */
    REQUEST_DECIDE_LEGAL,

    /** Start, complete, skip and cancel processes (requirement 062). */
    PROCESS_RUN,

    /** Process templates and the schedules of processes (requirement 062). */
    PROCESS_TEMPLATE_WRITE,

    /** Record and undo sales, which change the ownerships (requirement 063). */
    SALE_RECORD,

    /** See financing data: loans, the tax overview and the finance report (requirement 068, decision 236). */
    FINANCE_READ,

    /** Export reports and lists as Excel or CSV (requirement 069, decision 224). */
    REPORT_EXPORT,

    /** See the document inbox from Paperless-ngx and ignore documents in it (requirement 164, decision 429). */
    DOCUMENT_INBOX,

    /** See the request to support the costs of the project with a donation (requirement 205, decision 582). */
    DONATION_NOTICE
}
