package org.opentenancy.documents;

/**
 * A document of the document list with what it belongs to: the property (also of a lease or ticket), the lease
 * reference, the ticket title or the contact name. Names can be personal data.
 */
record DocumentListEntry(Document document, Long propertyId, String propertyName, String leaseReference,
        String ticketTitle, String contactName) {

    @Override
    public String toString() {
        return "DocumentListEntry[id=" + document.id() + ", redacted]";
    }
}
