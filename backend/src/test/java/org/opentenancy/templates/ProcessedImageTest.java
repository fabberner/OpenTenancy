package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.opentenancy.shared.pdf.ImageSizeTest;
import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;

/** Images of letter templates (finding 5.3 of the open-source audit: the size is checked before decoding). */
class ProcessedImageTest {

    @Test
    void anImageWithinTheLimitsIsKept() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", out);

        ProcessedImage image = ProcessedImage.of(out.toByteArray());

        assertThat(image.width()).isEqualTo(40);
        assertThat(image.height()).isEqualTo(30);
    }

    @Test
    void aDeclaredHugeImageIsRefusedBeforeDecoding() {
        assertThatThrownBy(() -> ProcessedImage.of(ImageSizeTest.declaredPng(100_000, 100_000)))
                .isInstanceOfSatisfying(ErrorResponseException.class,
                        e -> assertThat(e.getBody().getDetail()).contains("4,000 × 4,000"));
    }
}
