package org.opentenancy.templates;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.pdf.ImageSize;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * An image for the library (decision 155), written again so that it carries no metadata (EXIF, GPS, comments): PNG
 * stays PNG (with transparency), JPEG stays JPEG in RGB. Pure.
 */
record ProcessedImage(String mediaType, byte[] content, int width, int height) {

    static final int MAX_BYTES = 1024 * 1024;
    static final int MAX_PIXELS = 4000;

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    static ProcessedImage of(byte[] file) {
        if (file.length == 0 || file.length > MAX_BYTES) {
            throw unsupported("Images may have at most 1 MB.");
        }
        boolean png = startsWith(file, PNG);
        if (!png && !startsWith(file, JPEG)) {
            throw unsupported("Only PNG and JPEG images are supported.");
        }
        // The size comes from the header first, so a small file declaring a huge image is never decoded.
        ImageSize size = ImageSize.of(file);
        if (size != null && (size.width() > MAX_PIXELS || size.height() > MAX_PIXELS)) {
            throw unsupported("Images may have at most 4,000 × 4,000 pixels.");
        }
        BufferedImage image;
        try {
            image = size == null ? null : ImageIO.read(new ByteArrayInputStream(file));
        } catch (IOException | RuntimeException _) {
            image = null;
        }
        if (image == null) {
            throw unsupported("The image cannot be read; JPEG images must be RGB, not CMYK.");
        }
        if (image.getWidth() > MAX_PIXELS || image.getHeight() > MAX_PIXELS) {
            throw unsupported("Images may have at most 4,000 × 4,000 pixels.");
        }
        byte[] content = png ? writePng(image) : writeJpeg(rgb(image));
        if (content.length > MAX_BYTES) {
            throw unsupported("Images may have at most 1 MB.");
        }
        return new ProcessedImage(png ? "image/png" : "image/jpeg", content, image.getWidth(), image.getHeight());
    }

    private static BufferedImage rgb(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_INT_RGB) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.drawImage(image, 0, 0, java.awt.Color.WHITE, null);
        g.dispose();
        return rgb;
    }

    private static byte[] writePng(BufferedImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static byte[] writeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.92f);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static boolean startsWith(byte[] file, byte[] prefix) {
        return file.length >= prefix.length && Arrays.equals(file, 0, prefix.length, prefix, 0, prefix.length);
    }

    static ErrorResponseException unsupported(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setProperty("code", ProblemCodes.TEMPLATE_IMAGE_UNSUPPORTED);
        return new ErrorResponseException(HttpStatus.BAD_REQUEST, problem, null);
    }

    @Override
    public String toString() {
        return "ProcessedImage[" + mediaType + ", " + width + "x" + height + "]";
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ProcessedImage p && p.mediaType.equals(mediaType)
                && Arrays.equals(p.content, content);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(content);
    }
}
