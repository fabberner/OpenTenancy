package org.opentenancy.shared.pdf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * The size of an image from its header, read before the image is decoded (finding 5.3 of the open-source audit): a
 * small file can declare a huge image, and decoding it would fill the memory.
 *
 * @param width  pixels across
 * @param height pixels down
 */
public record ImageSize(int width, int height) {

    /** The number of pixels. */
    public long pixels() {
        return (long) width * height;
    }

    /** The size of the first image in the file; null when no reader knows the format or the header is unreadable. */
    public static ImageSize of(byte[] content) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = stream == null ? null : ImageIO.getImageReaders(stream);
            if (readers == null || !readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                return new ImageSize(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException _) {
            return null;
        }
    }
}
