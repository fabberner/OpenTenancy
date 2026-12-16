package org.opentenancy.accounting;

import java.math.BigDecimal;

/**
 * Published when a bill is linked to a ticket (requirement 018), so the ticket records it in its history within the
 * same transaction. The invoice number is no personal data.
 */
public record TicketBillLinked(long ticketId, long billId, String invoiceNumber, BigDecimal grossAmount) {
}
