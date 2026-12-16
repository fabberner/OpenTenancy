package org.opentenancy.documents;

/**
 * A document was shared with the portal (requirement 027), by flag or automatically when it was generated for the
 * tenant; published inside the transaction. Exactly one of the owners is set, as in the document.
 */
public record DocumentShared(long documentId, Long propertyId, Long unitId, Long contactId, Long leaseId,
        Long ticketId, DocumentCategory category) {
}
