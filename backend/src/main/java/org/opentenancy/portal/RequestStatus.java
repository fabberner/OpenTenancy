package org.opentenancy.portal;

/**
 * Status of a request from the portal (requirement 059, decision 169): submitted → in review ⇄ waiting for the
 * requester → approved or rejected; withdrawn by the requester while open. Decided and withdrawn requests are final.
 * Pure.
 */
enum RequestStatus {
    SUBMITTED,
    IN_REVIEW,
    WAITING_FOR_REQUESTER,
    APPROVED,
    REJECTED,
    WITHDRAWN;

    boolean open() {
        return this == SUBMITTED || this == IN_REVIEW || this == WAITING_FOR_REQUESTER;
    }

    /** A staff member opened the request: only a submitted request changes. */
    RequestStatus reviewed() {
        return this == SUBMITTED ? IN_REVIEW : this;
    }

    /** Staff ask the requester a question. */
    RequestStatus asked() {
        return WAITING_FOR_REQUESTER;
    }

    /** The requester answered: a question is answered, otherwise nothing changes. */
    RequestStatus answered() {
        return this == WAITING_FOR_REQUESTER ? IN_REVIEW : this;
    }
}
