package org.opentenancy.tickets;

/**
 * The management wrote a comment the reporter sees in the portal; published inside the transaction so the portal can
 * notify the reporter (requirement 145, decision 385).
 */
public record TicketReplied(long ticketId, long reporterContactId) {
}
