package org.opentenancy.documents;

import java.time.Instant;
import java.time.LocalDate;

/** Metadata of a stored document (requirement 005). The file name can contain personal data. */
record Document(
        long id,
        DocumentTarget target,
        String unitName,
        String fileName,
        String mimeType,
        long sizeBytes,
        String sha256,
        String storageKey,
        DocumentCategory category,
        String description,
        LocalDate retentionUntil,
        LocalDate validUntil,
        String pictureType,
        String caption,
        PortalAudience portalAudience,
        Instant sharedAt,
        Instant createdAt,
        Long paperlessDocumentId,
        /** Processing of the text (requirement 167); null for documents not yet seen by the text job. */
        DocumentTextStatus textStatus,
        /** Detected as XRechnung or ZUGFeRD when stored (requirement 182). */
        boolean eInvoice,
        /** The newest recorded bill this document belongs to (requirement 170, decision 627); null if none. */
        DocumentBill bill,
        /** Belongs to a note or shows an access code: only for users who may see personal data, like contact documents. */
        boolean personal,
        int version) {

    /** The thumbnail of a picture is stored next to it (requirement 049). */
    String thumbnailKey() {
        return storageKey + ".thumb";
    }

    /** Only for users who may see personal data (decision 10). */
    boolean restricted() {
        return target.isContact() || personal;
    }

    /** Shared with the portal at all (tenants, owners or both). */
    boolean portalVisible() {
        return portalAudience != PortalAudience.NONE;
    }

    /** Retained documents cannot be deleted before the end of {@code retentionUntil}. */
    boolean retainedOn(LocalDate day) {
        return retentionUntil != null && !retentionUntil.isBefore(day);
    }

    @Override
    public String toString() {
        return "Document[id=" + id + ", redacted]";
    }
}
