package org.opentenancy.communication;

/**
 * Published when a letter to the contractor of a ticket was written (requirement 018/019), so the ticket records it
 * in its history in the same transaction. The subject can contain personal data.
 */
public record TicketLetterWritten(long ticketId, long documentId, String subject) {

    @Override
    public String toString() {
        return "TicketLetterWritten[ticketId=" + ticketId + ", documentId=" + documentId + "]";
    }
}
