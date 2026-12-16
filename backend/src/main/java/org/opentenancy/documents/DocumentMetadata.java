package org.opentenancy.documents;

import java.time.LocalDate;

/**
 * The changeable values of a document; {@code validUntil} e.g. of an energy certificate (requirement 047); picture type
 * and caption only for pictures (requirement 049) – a picture without type is of type {@link #OTHER_PICTURE}.
 */
record DocumentMetadata(DocumentCategory category, String description, LocalDate retentionUntil, LocalDate validUntil,
        String pictureType, String caption) {

    /** The type of pictures without a chosen type. */
    static final String OTHER_PICTURE = "OTHER";

    DocumentMetadata {
        if (category == DocumentCategory.PICTURE) {
            pictureType = pictureType == null || pictureType.isBlank() ? OTHER_PICTURE : pictureType.strip();
            caption = caption == null || caption.isBlank() ? null : caption.strip();
        } else {
            pictureType = null;
            caption = null;
        }
    }

    DocumentMetadata(DocumentCategory category, String description, LocalDate retentionUntil, LocalDate validUntil) {
        this(category, description, retentionUntil, validUntil, null, null);
    }

    DocumentMetadata(DocumentCategory category, String description, LocalDate retentionUntil) {
        this(category, description, retentionUntil, null);
    }

    @Override
    public String toString() {
        return "DocumentMetadata[category=" + category + ", redacted]";
    }
}
