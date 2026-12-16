package org.opentenancy.tickets;

/** Entries of the ticket history (requirement 018). */
public enum TicketEventType {
    CREATED,
    STATUS,
    COMMENT,
    ASSIGNED,
    VENDOR,
    ORDERED,
    BILL_LINKED,
    /** A letter to the contractor (requirement 019), with its PDF. */
    LETTER,
    /** The contractor link was sent or renewed (requirement 184). */
    CONTRACTOR_LINK,
    CONTRACTOR_ACCEPTED,
    /** Declined with the reason as text. */
    CONTRACTOR_DECLINED,
    /** The contractor proposed dates. */
    CONTRACTOR_SLOTS,
    /** Staff confirmed a date; it is an appointment of the ticket. */
    CONTRACTOR_DATE,
    CONTRACTOR_MESSAGE,
    MESSAGE_TO_CONTRACTOR,
    /** Reported done with a note and photos (decision 530). */
    CONTRACTOR_DONE,
    /** The invoice uploaded through the link, as document of the ticket. */
    CONTRACTOR_INVOICE,
    /** The reporting tenant says the repair is not done (decision 530). */
    NOT_DONE
}
