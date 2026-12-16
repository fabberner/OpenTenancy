package org.opentenancy.documents;

import java.time.LocalDate;

/** The recorded bill a document belongs to (requirement 170, decision 627). */
record DocumentBill(long id, String invoiceNumber, LocalDate invoiceDate) {

    @Override
    public String toString() {
        return "DocumentBill[id=" + id + ", redacted]";
    }
}
