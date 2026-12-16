package org.opentenancy.communication;

/** Delivery status of an email in the outbox (ADR-014). */
enum EmailStatus {
    QUEUED,
    SENT,
    FAILED
}
