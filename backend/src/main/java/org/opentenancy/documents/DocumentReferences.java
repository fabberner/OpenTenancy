package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;

import org.springframework.stereotype.Component;

/**
 * Lets other modules check for documents before deleting their objects (requirement 005): properties, units and
 * contacts with documents cannot be deleted.
 */
@Component
public class DocumentReferences {

    private final DocumentRepository documents;

    DocumentReferences(DocumentRepository documents) {
        this.documents = documents;
    }

    /** Documents of the property itself or of one of its units. */
    public boolean existForProperty(long propertyId) {
        return documents.existsFor(DOCUMENT.PROPERTY_ID.eq(propertyId));
    }

    public boolean existForUnit(long unitId) {
        return documents.existsFor(DOCUMENT.UNIT_ID.eq(unitId));
    }

    public boolean existForContact(long contactId) {
        return documents.existsFor(DOCUMENT.CONTACT_ID.eq(contactId));
    }
}
