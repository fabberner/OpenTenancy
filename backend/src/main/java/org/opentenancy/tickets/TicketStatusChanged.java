package org.opentenancy.tickets;

/**
 * The status of a ticket changed; published inside the transaction so the portal can notify the reporter
 * (requirement 027, decision 95). {@code reporterContactId} is empty if nobody is recorded as reporter.
 */
public record TicketStatusChanged(long ticketId, Long reporterContactId, TicketStatus status) {
}
