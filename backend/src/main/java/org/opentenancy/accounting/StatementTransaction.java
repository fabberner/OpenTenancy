package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One transaction read from a bank statement file. Name, IBAN and purpose are personal data. For SEPA direct debits
 * (requirement 181) the end-to-end reference, the return reason of a returned debit, the charges of the bank and the
 * payment information id of a batch.
 */
record StatementTransaction(LocalDate bookingDate, LocalDate valueDate, BigDecimal amount, PaymentDirection direction,
        String counterpartyName, String counterpartyIban, String purpose, String bankReference, String endToEndId,
        String returnReason, BigDecimal chargesAmount, String batchId) {

    StatementTransaction(LocalDate bookingDate, LocalDate valueDate, BigDecimal amount, PaymentDirection direction,
            String counterpartyName, String counterpartyIban, String purpose, String bankReference) {
        this(bookingDate, valueDate, amount, direction, counterpartyName, counterpartyIban, purpose, bankReference,
                null, null, null, null);
    }

    @Override
    public String toString() {
        return "StatementTransaction[bookingDate=" + bookingDate + ", direction=" + direction + ", redacted]";
    }
}
