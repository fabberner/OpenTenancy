package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Documents as files in the desktop app (requirement 100). */
class FileSystemDocumentStorageTest {

    @TempDir
    Path root;

    @Test
    void storesReadsAndDeletesByKey() throws IOException {
        FileSystemDocumentStorage storage = new FileSystemDocumentStorage(root.resolve("documents"));
        byte[] content = "Mietvertrag".getBytes(StandardCharsets.UTF_8);

        storage.put("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab", new ByteArrayInputStream(content), content.length,
                "application/pdf");
        storage.put("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab.thumb", new ByteArrayInputStream(content),
                content.length, "image/jpeg");

        try (InputStream in = storage.get("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab")) {
            assertThat(in.readAllBytes()).isEqualTo(content);
        }
        assertThat(root.resolve("documents/7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab")).exists();
        try (var files = Files.list(root.resolve("documents/7"))) {
            assertThat(files.map(p -> p.getFileName().toString())).noneMatch(name -> name.endsWith(".tmp"));
        }

        storage.delete("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab");
        storage.delete("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab");
        assertThat(storage.find("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab")).isEmpty();
        assertThatThrownBy(() -> storage.get("7/0b1c2d3e-aaaa-bbbb-cccc-1234567890ab"))
                .isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void refusesKeysOutsideTheFolder() {
        FileSystemDocumentStorage storage = new FileSystemDocumentStorage(root);
        for (String key : new String[] {"../secret", "7/../../secret", "/etc/passwd", "7/.hidden", "abc/def", ""}) {
            assertThatThrownBy(() -> storage.find(key)).as(key).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void keepsTheOldFileWhenAnUploadIsShorterThanAnnounced() {
        FileSystemDocumentStorage storage = new FileSystemDocumentStorage(root);
        assertThatThrownBy(() -> storage.put("1/doc", new ByteArrayInputStream(new byte[3]), 10, "text/plain"))
                .isInstanceOf(UncheckedIOException.class);
        assertThat(storage.find("1/doc")).isEmpty();
        assertThat(root.resolve("1")).isEmptyDirectory();
    }
}
