package org.opentenancy.shared.pdf;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;

import javax.imageio.ImageIO;

/** Small JPEG copies of photos for PDFs (handover protocol, site inspection protocol). */
public final class Thumbnails {

    /** Larger images are not decoded (finding 5.3 of the open-source audit); as for uploaded pictures. */
    static final long MAX_PIXELS = 60_000_000L;

    private Thumbnails() {
    }

    /** A JPEG thumbnail at most {@code maxWidth} wide as data URI; null for files that are no readable image. */
    public static String dataUri(byte[] content, String mimeType, int maxWidth) {
        if (content == null || mimeType == null || !mimeType.startsWith("image/")) {
            return null;
        }
        ImageSize size = ImageSize.of(content);
        if (size == null || size.pixels() <= 0 || size.pixels() > MAX_PIXELS) {
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(content));
            if (image == null) {
                return null;
            }
            int width = Math.min(maxWidth, image.getWidth());
            int height = Math.max(1, image.getHeight() * width / image.getWidth());
            BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, width, height, Color.WHITE, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "jpg", out);
            return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
