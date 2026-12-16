package org.opentenancy.accounting;

/** Status of a bill (requirement 012): void bills stay visible but do not count. */
enum BillStatus {
    RECORDED,
    VOID
}
