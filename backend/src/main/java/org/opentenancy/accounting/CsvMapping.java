package org.opentenancy.accounting;

/**
 * How to read the CSV export of a bank (requirement 008): separator, encoding, date and number format and the
 * header names of the columns. The amount is signed: negative amounts are outgoing payments.
 */
record CsvMapping(
        String delimiter,
        String encoding,
        String dateFormat,
        String decimalSeparator,
        String bookingDateColumn,
        String valueDateColumn,
        String amountColumn,
        String counterpartyNameColumn,
        String counterpartyIbanColumn,
        String purposeColumn,
        String referenceColumn) {
}
