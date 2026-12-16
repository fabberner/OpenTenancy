package org.opentenancy.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Password-protected exports (requirement 206, ADR-063). */
class EncryptedZipTest {

    private static final String PASSWORD = "Geheim-2026!";
    private static final byte[] CONTENT = "Mietvertrag Schulz".repeat(1000).getBytes(StandardCharsets.UTF_8);

    @TempDir
    private Path folder;

    @Test
    void thePasswordOpensTheExport() throws IOException {
        Path file = encrypted();
        Path target = folder.resolve("plain.zip");

        assertThat(EncryptedZip.matches(file)).isTrue();
        assertThat(EncryptedZip.decrypt(file, PASSWORD, target)).isTrue();
        assertThat(target).hasBinaryContent(CONTENT);
    }

    @Test
    void aWrongPasswordIsRefused() throws IOException {
        assertThat(EncryptedZip.decrypt(encrypted(), "Geheim-2027!", folder.resolve("plain.zip"))).isFalse();
    }

    @Test
    void theFileTellsNothingAboutItsContent() throws IOException {
        // The names of the documents are inside: a ZIP shows the names of encrypted entries to everyone.
        String raw = Files.readString(encrypted(), StandardCharsets.ISO_8859_1);

        assertThat(raw).contains(EncryptedZip.ENTRY).doesNotContain("Schulz");
    }

    @Test
    void otherFilesAreNoProtectedExports() throws IOException {
        Path text = Files.writeString(folder.resolve("text.zip"), "no zip");

        assertThat(EncryptedZip.matches(text)).isFalse();
    }

    private Path encrypted() throws IOException {
        Path file = folder.resolve("export.zip");
        try (OutputStream out = Files.newOutputStream(file)) {
            EncryptedZip.write(out, PASSWORD, inner -> inner.write(CONTENT));
        }
        return file;
    }
}
