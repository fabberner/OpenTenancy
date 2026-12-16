package org.opentenancy.documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.TimeUnit;

import org.opentenancy.shared.api.FieldValidationException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

/**
 * Profile pictures for other modules (requirement 112): a square JPEG of {@link #SIZE} pixels, re-encoded without
 * metadata (location data of photos are personal data). JPEG, PNG, GIF and WebP are read; anything else is rejected
 * with the field error {@code file/FileType}.
 */
public final class ProfilePictureImage {

    /** Side of a stored profile picture in pixels. */
    public static final int SIZE = 256;
    /** Largest accepted upload. */
    public static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;

    private ProfilePictureImage() {
    }

    /**
     * The profile picture cut from an uploaded image.
     *
     * @param x    left edge of the square in pixels of the upright image; null: centered
     * @param y    top edge of the square; null: centered
     * @param side side of the square; null: the largest that fits
     */
    public static byte[] of(byte[] content, Integer x, Integer y, Integer side) {
        return PictureProcessor.square(content, x, y, side, SIZE);
    }

    /** The profile picture of an upload; an empty or too large file is rejected with {@code file/FileSize}. */
    public static byte[] fromUpload(MultipartFile file, Integer x, Integer y, Integer side) {
        if (file.isEmpty() || file.getSize() > MAX_UPLOAD_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return of(file.getBytes(), x, y, side);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The JPEG, cached privately: the address the frontend uses carries the version, so a new picture is fetched. */
    public static ResponseEntity<byte[]> response(byte[] content, int version) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePrivate())
                .eTag("\"" + version + "\"")
                .body(content);
    }
}
