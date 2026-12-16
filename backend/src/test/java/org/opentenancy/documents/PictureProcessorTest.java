package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.imageio.ImageIO;

import org.opentenancy.documents.PictureProcessor.Processed;
import org.opentenancy.shared.api.FieldValidationException;
import org.junit.jupiter.api.Test;

/** Pictures (requirement 049): orientation, thumbnail, metadata removed, formats. */
class PictureProcessorTest {

    private static final String SECRET = "GPS 52.5200N 13.4050E Hauptstrasse 1";

    @Test
    void appliesTheExifOrientationAndRemovesAllMetadata() throws IOException {
        // A photo taken in portrait: stored 64 × 48, EXIF orientation 6 (rotate 90° clockwise).
        byte[] photo = withExif(jpeg(64, 48), 6, SECRET);
        assertThat(PictureProcessor.orientation(photo)).isEqualTo(6);
        assertThat(new String(photo, StandardCharsets.ISO_8859_1)).contains(SECRET);

        Processed processed = PictureProcessor.process(photo);

        BufferedImage stored = read(processed.picture());
        assertThat(stored.getWidth()).isEqualTo(48);
        assertThat(stored.getHeight()).isEqualTo(64);
        assertThat(new String(processed.picture(), StandardCharsets.ISO_8859_1)).doesNotContain(SECRET)
                .doesNotContain("Exif");
        assertThat(PictureProcessor.orientation(processed.picture())).isEqualTo(1);
        assertThat(new String(processed.thumbnail(), StandardCharsets.ISO_8859_1)).doesNotContain(SECRET);
    }

    @Test
    void profilePicturesAreUprightSquaresWithoutMetadata() throws IOException {
        // Stored 64 × 48 with orientation 6: upright it is 48 × 64; the centered square is 48 × 48.
        byte[] photo = withExif(jpeg(64, 48), 6, SECRET);

        byte[] centered = PictureProcessor.square(photo, null, null, null, 32);
        assertThat(read(centered).getWidth()).isEqualTo(32);
        assertThat(read(centered).getHeight()).isEqualTo(32);
        assertThat(new String(centered, StandardCharsets.ISO_8859_1)).doesNotContain(SECRET).doesNotContain("Exif");

        // A square outside the picture is moved inside and made to fit.
        byte[] clamped = ProfilePictureImage.of(photo, 1000, -5, 500);
        assertThat(read(clamped).getWidth()).isEqualTo(ProfilePictureImage.SIZE);
        assertThat(read(clamped).getHeight()).isEqualTo(ProfilePictureImage.SIZE);
    }

    @Test
    void orientationsMirrorAndRotateTheRightWay() {
        // A red pixel in the top left corner of a 3 × 2 picture.
        BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, Color.RED.getRGB());

        assertThat(red(PictureProcessor.oriented(image, 1))).isEqualTo("0,0 of 3x2");
        assertThat(red(PictureProcessor.oriented(image, 2))).isEqualTo("2,0 of 3x2");
        assertThat(red(PictureProcessor.oriented(image, 3))).isEqualTo("2,1 of 3x2");
        assertThat(red(PictureProcessor.oriented(image, 4))).isEqualTo("0,1 of 3x2");
        assertThat(red(PictureProcessor.oriented(image, 5))).isEqualTo("0,0 of 2x3");
        assertThat(red(PictureProcessor.oriented(image, 6))).isEqualTo("1,0 of 2x3");
        assertThat(red(PictureProcessor.oriented(image, 7))).isEqualTo("1,2 of 2x3");
        assertThat(red(PictureProcessor.oriented(image, 8))).isEqualTo("0,2 of 2x3");
    }

    @Test
    void thumbnailsHaveALongestSideOf480Pixels() throws IOException {
        Processed landscape = PictureProcessor.process(jpeg(1200, 900));
        assertThat(read(landscape.thumbnail()).getWidth()).isEqualTo(480);
        assertThat(read(landscape.thumbnail()).getHeight()).isEqualTo(360);
        assertThat(read(landscape.picture()).getWidth()).isEqualTo(1200);

        BufferedImage portrait = read(PictureProcessor.thumbnail(jpeg(500, 2000)));
        assertThat(portrait.getHeight()).isEqualTo(480);
        assertThat(portrait.getWidth()).isEqualTo(120);

        // Small pictures keep their size.
        assertThat(read(PictureProcessor.process(jpeg(300, 200)).thumbnail()).getWidth()).isEqualTo(300);
    }

    @Test
    void pngAndWebpBecomeJpeg() throws IOException {
        BufferedImage transparent = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(transparent, "png", png);
        Processed fromPng = PictureProcessor.process(png.toByteArray());
        assertThat(fromPng.picture()).startsWith((byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
        // Transparent areas become white.
        assertThat(read(fromPng.picture()).getRGB(5, 5) & 0xFFFFFF).isGreaterThan(0xF0F0F0);

        // A lossless WebP of 1 × 1 pixel.
        byte[] webp = Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==");
        assertThat(read(PictureProcessor.process(webp).picture()).getWidth()).isEqualTo(1);

        assertThat(PictureProcessor.jpegName("Fassade.png")).isEqualTo("Fassade.jpg");
        assertThat(PictureProcessor.jpegName("Plan")).isEqualTo("Plan.jpg");
    }

    @Test
    void brokenFilesAreRejected() {
        byte[] truncated = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1};
        assertThatThrownBy(() -> PictureProcessor.process(truncated)).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> PictureProcessor.process("%PDF-1.4".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(FieldValidationException.class);
    }

    private static String red(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) == 0xFF0000) {
                    return x + "," + y + " of " + image.getWidth() + "x" + image.getHeight();
                }
            }
        }
        return "none";
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }

    private static BufferedImage read(byte[] content) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(content));
    }

    /** Inserts an APP1 EXIF segment with the orientation and an image description after the APP0 segment. */
    static byte[] withExif(byte[] jpeg, int orientation, String description) {
        byte[] text = (description + "\0").getBytes(StandardCharsets.ISO_8859_1);
        int dataOffset = 8 + 2 + 2 * 12 + 4;
        ByteBuffer tiff = ByteBuffer.allocate(dataOffset + text.length);
        tiff.put(new byte[] {'M', 'M', 0, 42}).putInt(8);
        tiff.putShort((short) 2);
        // 0x010E ImageDescription, ASCII, stored after the IFD.
        tiff.putShort((short) 0x010E).putShort((short) 2).putInt(text.length).putInt(dataOffset);
        // 0x0112 Orientation, SHORT, the value in the entry.
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0);
        tiff.putInt(0);
        tiff.put(text);
        byte[] exif = ByteBuffer.allocate(6 + tiff.capacity()).put("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1))
                .put(tiff.array()).array();

        int app0End = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, app0End);
        out.write(0xFF);
        out.write(0xE1);
        out.write((exif.length + 2) >> 8);
        out.write((exif.length + 2) & 0xFF);
        out.write(exif, 0, exif.length);
        out.write(jpeg, app0End, jpeg.length - app0End);
        return out.toByteArray();
    }
}
