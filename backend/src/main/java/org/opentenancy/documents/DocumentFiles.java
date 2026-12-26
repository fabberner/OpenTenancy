package org.opentenancy.documents;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.stereotype.Component;

/**
 * Raw file access for the full export and import (requirement 155, ADR-048): reading a stored file by its key and
 * storing a file under a new key of the current organization. Documents themselves are created through
 * {@link DocumentArchive}; this facade only moves bytes.
 */
@Component
public class DocumentFiles {

    /** The preview of a picture is stored beside it under this suffix. */
    public static final String THUMBNAIL_SUFFIX = ".thumb";

    /** Type of a file whose content is none of the allowed types: served only as download (decision 545). */
    public static final String DOWNLOAD_ONLY = "application/octet-stream";

    /** Leading bytes needed by {@link #typeOf(byte[], String)}. */
    public static final int HEADER_LENGTH = FileType.HEADER_LENGTH;

    private final DocumentStorage storage;

    DocumentFiles(DocumentStorage storage) {
        this.storage = storage;
    }

    /** The content, or empty if the object is missing or not the organization's; the caller closes the stream. */
    public Optional<InputStream> open(String storageKey) {
        return own(storageKey) ? storage.find(storageKey) : Optional.empty();
    }

    /** Stores the content under a new key of the current organization and returns the key. */
    public String store(InputStream content, long length, String contentType) {
        String key = TenantContext.currentTenant().orElseThrow() + "/" + UUID.randomUUID();
        storage.put(key, content, length, contentType);
        return key;
    }

    /** Stores the content under a given key, e.g. the preview beside a stored picture. */
    public void storeAt(String key, InputStream content, long length, String contentType) {
        storage.put(key, content, length, contentType);
    }

    /**
     * The type of a file determined by its first bytes, as for uploads (requirement 188, decision 545): one of the
     * allowed types, or {@link #DOWNLOAD_ONLY}. The type a file claims (e.g. in an export) is not trusted; XML and
     * emails, whose check by the first bytes is weak (an HTML page starts with "<" too), are kept only when the file
     * claims exactly that type – they are never shown inline.
     */
    public static String typeOf(byte[] header, String claimed) {
        return FileType.sniff(header).map(type -> switch (type) {
            case XML, EML -> type.mimeType().equals(claimed) ? claimed : DOWNLOAD_ONLY;
            default -> type.mimeType();
        }).orElse(DOWNLOAD_ONLY);
    }

    public void delete(String storageKey) {
        if (own(storageKey)) {
            storage.delete(storageKey);
        }
    }

    /** Keys start with the organization: a key from another one is never read or deleted. */
    private static boolean own(String storageKey) {
        return storageKey.startsWith(TenantContext.currentTenant().orElseThrow() + "/");
    }
}
