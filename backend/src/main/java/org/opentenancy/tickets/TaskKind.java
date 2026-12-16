package org.opentenancy.tickets;

/** Occasion of a generated task (requirement 017, decision 51). */
enum TaskKind {
    STATEMENT_DEADLINE,
    METER_CALIBRATION,
    MAINTENANCE,
    LEASE_END,
    CONSENT_DEADLINE,
    SUBSIDY_BINDING,
    /** An energy certificate or insurance policy expires (requirement 047, decision 138). */
    DOCUMENT_EXPIRY,
    /** A lease of a subsidized apartment lacks a fitting WBS (requirement 048, decision 141). */
    WBS_CHECK,
    /** The subsidy binding of a unit has passed and waits for confirmation (decision 143). */
    SUBSIDY_END_CONFIRM,
    /** An owner confirmed the end of a subsidy binding in the portal (decision 144); never closed by the job. */
    SUBSIDY_END_CONFIRMED_BY_OWNER,
    /** A bulk run the user started is done (requirement 026); not generated from facts, never closed by the job. */
    BULK_RUN_FINISHED,
    /** A tenant asked in the portal to change data the management keeps (requirement 027); never closed by the job. */
    PORTAL_REQUEST,
    /** A lease has a move-in but no landlord confirmation (§ 19 BMG, requirement 061, decision 177). */
    LANDLORD_CONFIRMATION_DUE,
    /** A sublease permission ends (requirement 061, decision 176). */
    SUBLEASE_PERMISSION_END,
    /** A step of a running process (requirement 062); opened and closed by the process, never by the job. */
    PROCESS_STEP,
    /** The fixed interest of a loan ends in six months (requirement 070, decision 235). */
    LOAN_FIXED_INTEREST_END,
    /** The last day of notice of a service contract comes up (requirement 174, decision 475). */
    CONTRACT_NOTICE,
    /** A recurring inspection is due (requirement 175); replaces MAINTENANCE for generated tasks. */
    INSPECTION,
    /** A backup problem of a self-hosted installation (requirement 083); opened and closed by the backup monitor. */
    BACKUP,
    /** The active budget of a WEG does not continue into the next year (requirement 029, decision 105, 612). */
    BUDGET_MISSING
}
