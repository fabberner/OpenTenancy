package org.opentenancy.shared.bulk;

/** What a bulk run does (requirement 026); one {@link BulkAction} per kind. */
public enum BulkKind {
    INDEX_INCREASES,
    COMPARATIVE_INCREASES,
    INCREASE_LETTERS,
    RECORD_INCREASE_RECEIPT,
    STATEMENT_RUNS,
    STATEMENT_FINALIZE,
    STATEMENT_LETTERS,
    STATEMENT_SENDING,
    PREPAYMENT_ACCEPTANCE
}
