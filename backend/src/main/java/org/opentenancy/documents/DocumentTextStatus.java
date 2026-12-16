package org.opentenancy.documents;

/** Where the text of a document is in its processing (requirements 167, 168). */
public enum DocumentTextStatus {
    /** Stored, the text layer is read next. */
    PENDING,
    /** No usable text layer: waits for text recognition. */
    OCR_PENDING,
    /** Being recognized. */
    OCR_RUNNING,
    /** Text stored (possibly empty). */
    DONE,
    /** Could not be read; "Try again" sets it back. */
    FAILED,
    /** Not read: gallery pictures and types without text (HEIC, Word, Excel, emails; decisions 440, 441). */
    SKIPPED;

    /** Still waiting for or in processing. */
    public boolean working() {
        return this == PENDING || this == OCR_PENDING || this == OCR_RUNNING;
    }

    /** The status a new document starts with. */
    static DocumentTextStatus initial(DocumentCategory category, FileType type) {
        if (category == DocumentCategory.PICTURE) {
            return SKIPPED;
        }
        return switch (type) {
            case PDF, JPEG, PNG, WEBP -> PENDING;
            case HEIC, DOCX, XLSX, EML, XML -> SKIPPED;
        };
    }
}
