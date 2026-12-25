package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PublicFileTest {

    @Test
    void textShowsNameTypeAndSizeButNotTheContent() {
        var file = new PublicListingService.PublicFile("front.jpg", "image/jpeg",
                "secret-bytes".getBytes(StandardCharsets.UTF_8));

        assertThat(file).hasToString("PublicFile[fileName=front.jpg, mimeType=image/jpeg, bytes=12]");
    }

    @Test
    void textOfAFileWithoutContentHasSizeZero() {
        assertThat(new PublicListingService.PublicFile("a.png", "image/png", null))
                .hasToString("PublicFile[fileName=a.png, mimeType=image/png, bytes=0]");
    }
}
