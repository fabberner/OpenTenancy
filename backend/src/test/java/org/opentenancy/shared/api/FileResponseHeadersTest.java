package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Rules for file responses (requirement 188, ADR-060). */
class FileResponseHeadersTest {

    @Test
    void picturesAndPdfsStayInlineWithSandboxAndNosniff() {
        for (String type : new String[] {"image/jpeg", "image/png", "image/webp", "application/pdf"}) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentDisposition(ContentDisposition.inline().filename("a").build());
            FileResponseHeaders.apply(headers, MediaType.parseMediaType(type));
            assertThat(headers.getContentDisposition().isInline()).as(type).isTrue();
            assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(headers.getFirst("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
        }
    }

    @Test
    void everythingElseBecomesADownloadKeepingItsName() {
        HttpHeaders inline = new HttpHeaders();
        inline.setContentDisposition(ContentDisposition.inline().filename("Plan ä.html", StandardCharsets.UTF_8)
                .build());
        FileResponseHeaders.apply(inline, MediaType.TEXT_HTML);
        assertThat(inline.getContentDisposition().isAttachment()).isTrue();
        assertThat(inline.getContentDisposition().getFilename()).isEqualTo("Plan ä.html");

        for (String type : new String[] {"text/html", "image/svg+xml", "application/xml", "text/javascript",
                "application/octet-stream", "text/calendar; charset=UTF-8"}) {
            HttpHeaders none = new HttpHeaders();
            FileResponseHeaders.apply(none, MediaType.parseMediaType(type));
            assertThat(none.getContentDisposition().isAttachment()).as(type).isTrue();
            assertThat(none.getFirst("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
        }
        HttpHeaders unknown = new HttpHeaders();
        FileResponseHeaders.apply(unknown, null);
        assertThat(unknown.getContentDisposition().isAttachment()).isTrue();
    }
}
