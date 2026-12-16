package org.opentenancy.documents;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.ExifIFD0Directory;
import org.opentenancy.shared.api.FieldValidationException;

/**
 * Pictures (requirements 027, 049): the stored picture is re-encoded as JPEG with the EXIF orientation applied, so
 * only the pixels are kept – location, camera and other metadata do not reach the archive (location data of photos
 * are personal data). A thumbnail with a longest side of 480 px is created next to it. JPEG, PNG, GIF and WebP are
 * read; anything else, or a broken file, is rejected. The size is checked before decoding, so a small file cannot
 * expand into a huge image.
 */
final class PictureProcessor {

    /** Photos of current phones have up to about 50 megapixels. */
    static final long MAX_PIXELS = 60_000_000L;
    /** Longest side of a thumbnail. */
    static final int THUMBNAIL_SIZE = 480;
    private static final float QUALITY = 0.85f;
    private static final float THUMBNAIL_QUALITY = 0.8f;
    private static final Set<String> FORMATS = Set.of("jpeg", "png", "gif", "webp");

    private PictureProcessor() {
    }

    /** The stored picture (JPEG) and its thumbnail. */
    record Processed(byte[] picture, byte[] thumbnail) {
    }

    static Processed process(byte[] content) {
        BufferedImage image = oriented(read(content), orientation(content));
        return new Processed(jpeg(image, QUALITY), jpeg(scaled(image), THUMBNAIL_QUALITY));
    }

    /** Only the thumbnail, e.g. of a picture stored before requirement 049. */
    static byte[] thumbnail(byte[] content) {
        return jpeg(scaled(oriented(read(content), orientation(content))), THUMBNAIL_QUALITY);
    }

    /**
     * A square profile picture (requirement 112): the square at {@code x}, {@code y} with side {@code side} (pixels of
     * the upright picture; without them the largest centered square), scaled to {@code size} and re-encoded as JPEG
     * without metadata.
     */
    static byte[] square(byte[] content, Integer x, Integer y, Integer side, int size) {
        BufferedImage image = oriented(read(content), orientation(content));
        int width = image.getWidth();
        int height = image.getHeight();
        int length = side == null ? Math.min(width, height) : Math.clamp(side, 1, Math.min(width, height));
        int left = x == null ? (width - length) / 2 : Math.clamp(x, 0, width - length);
        int top = y == null ? (height - length) / 2 : Math.clamp(y, 0, height - length);
        BufferedImage current = image.getSubimage(left, top, length, length);
        // Halving in steps keeps the picture sharp without aliasing.
        while (current.getWidth() / 2 >= size) {
            current = resize(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return jpeg(resize(current, size, size), QUALITY);
    }

    /** The file name with the extension of the stored JPEG. */
    static String jpegName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return (base.length() > 200 ? base.substring(0, 200) : base) + ".jpg";
    }

    private static BufferedImage read(byte[] content) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = stream == null ? null : ImageIO.getImageReaders(stream);
            if (readers == null || !readers.hasNext()) {
                throw notAnImage();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw notAnImage();
                }
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > MAX_PIXELS) {
                    throw new FieldValidationException("file", "ImageSize");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw notAnImage();
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (FieldValidationException e) {
            throw e;
        } catch (IOException | RuntimeException _) {
            throw notAnImage();
        }
    }

    /** The EXIF orientation (1 = upright … 8), 1 without or with unreadable metadata. */
    static int orientation(byte[] content) {
        try {
            ExifIFD0Directory exif = ImageMetadataReader.readMetadata(new ByteArrayInputStream(content))
                    .getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (exif != null && exif.containsTag(ExifDirectoryBase.TAG_ORIENTATION)) {
                int orientation = exif.getInt(ExifDirectoryBase.TAG_ORIENTATION);
                return orientation >= 1 && orientation <= 8 ? orientation : 1;
            }
        } catch (ImageProcessingException | MetadataException | IOException | RuntimeException _) {
            // Without readable metadata the picture is shown as stored.
        }
        return 1;
    }

    /** Applies the EXIF orientation and draws on white (transparent areas of PNGs, JPEG has no alpha). */
    static BufferedImage oriented(BufferedImage image, int orientation) {
        int width = image.getWidth();
        int height = image.getHeight();
        boolean swap = orientation >= 5;
        AffineTransform transform = new AffineTransform();
        switch (orientation) {
            case 2 -> transform.scale(-1, 1);
            case 3 -> transform.rotate(Math.PI);
            case 4 -> transform.scale(1, -1);
            case 5 -> {
                transform.rotate(Math.PI / 2);
                transform.scale(1, -1);
            }
            case 6 -> transform.rotate(Math.PI / 2);
            case 7 -> {
                transform.rotate(-Math.PI / 2);
                transform.scale(1, -1);
            }
            case 8 -> transform.rotate(-Math.PI / 2);
            default -> {
                // Upright.
            }
        }
        int targetWidth = swap ? height : width;
        int targetHeight = swap ? width : height;
        // Move the transformed picture back into the visible area.
        Rectangle2D bounds = transform.createTransformedShape(new Rectangle(0, 0, width, height)).getBounds2D();
        AffineTransform placed = AffineTransform.getTranslateInstance(-bounds.getX(), -bounds.getY());
        placed.concatenate(transform);

        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.drawImage(image, placed, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /** At most {@link #THUMBNAIL_SIZE} on the longest side; smaller pictures keep their size. */
    static BufferedImage scaled(BufferedImage image) {
        int longest = Math.max(image.getWidth(), image.getHeight());
        if (longest <= THUMBNAIL_SIZE) {
            return image;
        }
        BufferedImage current = image;
        // Halving in steps keeps the thumbnail sharp without aliasing.
        while (Math.max(current.getWidth(), current.getHeight()) / 2 >= THUMBNAIL_SIZE) {
            current = resize(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        double factor = (double) THUMBNAIL_SIZE / Math.max(current.getWidth(), current.getHeight());
        return resize(current, Math.max(1, (int) Math.round(current.getWidth() * factor)),
                Math.max(1, (int) Math.round(current.getHeight() * factor)));
    }

    private static BufferedImage resize(BufferedImage image, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] jpeg(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static FieldValidationException notAnImage() {
        return new FieldValidationException("file", "FileType");
    }
}
