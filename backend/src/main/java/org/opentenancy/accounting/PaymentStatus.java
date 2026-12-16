package org.opentenancy.accounting;

/**
 * OPEN: not assigned to a lease. ALLOCATED: assigned and fully allocated to charges. PARTIALLY_ALLOCATED: assigned,
 * the rest is credit of the lease. IGNORED: not rent-related (requirement 008). SPLIT: the bank transaction of a
 * payment split across several leases or unit accounts; its parts are payments of their own (requirement 214).
 */
public enum PaymentStatus {
    OPEN,
    ALLOCATED,
    PARTIALLY_ALLOCATED,
    IGNORED,
    /** A collected direct debit that came back, or the bank's return entry (requirement 181). */
    RETURNED,
    /** Split into parts for several leases or unit accounts (requirement 214, decisions 605, 606). */
    SPLIT
}
