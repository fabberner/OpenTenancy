package org.opentenancy.shared.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/** A small file declaring a huge image is never decoded (finding 5.3 of the open-source audit). */
public class ImageSizeTest {

    @Test
    void theSizeComesFromTheHeader() throws IOException {
        assertThat(ImageSize.of(png(30, 20))).isEqualTo(new ImageSize(30, 20));
        assertThat(ImageSize.of(declaredPng(200_000, 100_000))).isEqualTo(new ImageSize(200_000, 100_000));
        assertThat(ImageSize.of("no image".getBytes(StandardCharsets.UTF_8))).isNull();
    }

    @Test
    void thumbnailsSkipImagesThatAreTooLarge() throws IOException {
        assertThat(Thumbnails.dataUri(png(30, 20), "image/png", 10)).startsWith("data:image/jpeg;base64,");
        assertThat(Thumbnails.dataUri(declaredPng(200_000, 100_000), "image/png", 10)).isNull();
        assertThat(Thumbnails.dataUri("no image".getBytes(StandardCharsets.UTF_8), "image/png", 10)).isNull();
    }

    static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    /** The signature and the header chunk of a PNG of the given size, without any pixel data. */
    public static byte[] declaredPng(int width, int height) {
        ByteBuffer header = ByteBuffer.allocate(17);
        header.put("IHDR".getBytes(StandardCharsets.US_ASCII)).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        CRC32 crc = new CRC32();
        crc.update(header.array());
        return ByteBuffer.allocate(8 + 4 + 17 + 4)
                .put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})
                .putInt(13).put(header.array()).putInt((int) crc.getValue()).array();
    }
}
