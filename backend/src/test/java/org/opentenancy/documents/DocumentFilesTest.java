package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** The type of an imported file comes from its content (requirement 188, decision 545). */
class DocumentFilesTest {

    @Test
    void theContentDecidesNotTheClaimedType() {
        assertThat(DocumentFiles.typeOf(bytes("%PDF-1.7\n"), "image/png")).isEqualTo("application/pdf");
        assertThat(DocumentFiles.typeOf(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}, "text/html"))
                .isEqualTo("image/jpeg");
        assertThat(DocumentFiles.typeOf(bytes("plain text"), "application/pdf"))
                .isEqualTo(DocumentFiles.DOWNLOAD_ONLY);
    }

    @Test
    void xmlAndEmailsOnlyWhenClaimedBecauseTheirCheckIsWeak() {
        assertThat(DocumentFiles.typeOf(bytes("<html><script>"), "text/html")).isEqualTo(DocumentFiles.DOWNLOAD_ONLY);
        assertThat(DocumentFiles.typeOf(bytes("<html><script>"), "image/png")).isEqualTo(DocumentFiles.DOWNLOAD_ONLY);
        assertThat(DocumentFiles.typeOf(bytes("<?xml version="), "application/xml")).isEqualTo("application/xml");
        assertThat(DocumentFiles.typeOf(bytes("From: a@example.org"), "message/rfc822")).isEqualTo("message/rfc822");
        assertThat(DocumentFiles.typeOf(bytes("From: a@example.org"), "text/plain"))
                .isEqualTo(DocumentFiles.DOWNLOAD_ONLY);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
