package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FileTypeTest {

    static final byte[] PDF = ascii("%PDF-1.7\n%âãÏÓ\n");
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    static final byte[] WEBP = ascii("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ");
    static final byte[] HEIC = ascii("\u0000\u0000\u0000\u0018ftypheic\u0000\u0000\u0000\u0000");
    static final byte[] ZIP = {'P', 'K', 3, 4, 20, 0, 6, 0};
    static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

    @Test
    void detectsEachAllowedTypeFromContentAndExtension() {
        assertThat(FileType.detect("lease.pdf", PDF)).contains(FileType.PDF);
        assertThat(FileType.detect("photo.JPG", JPEG)).contains(FileType.JPEG);
        assertThat(FileType.detect("photo.jpeg", JPEG)).contains(FileType.JPEG);
        assertThat(FileType.detect("plan.png", PNG)).contains(FileType.PNG);
        assertThat(FileType.detect("photo.webp", WEBP)).contains(FileType.WEBP);
        assertThat(FileType.detect("IMG_0001.HEIC", HEIC)).contains(FileType.HEIC);
        assertThat(FileType.detect("letter.docx", ZIP)).contains(FileType.DOCX);
        assertThat(FileType.detect("list.xlsx", ZIP)).contains(FileType.XLSX);
    }

    @ParameterizedTest
    @CsvSource({
        "invoice.pdf, PNG",     // content does not match the extension
        "photo.png, PDF",
        "tool.exe, EXE",        // type not allowed
        "tool.pdf, EXE",        // renamed executable
        "archive.zip, ZIP",     // a plain ZIP archive is not an office document
        "noextension, PDF",
        "short.pdf, EMPTY",
    })
    void rejectsFilesWhoseContentDoesNotMatchAnAllowedType(String fileName, String content) {
        assertThat(FileType.detect(fileName, bytes(content))).isEmpty();
    }

    @Test
    void mimeTypesAreTheRegisteredOnes() {
        assertThat(FileType.PDF.mimeType()).isEqualTo("application/pdf");
        assertThat(FileType.HEIC.mimeType()).isEqualTo("image/heic");
        assertThat(FileType.XLSX.mimeType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    private static byte[] bytes(String name) {
        return switch (name) {
            case "PDF" -> PDF;
            case "PNG" -> PNG;
            case "EXE" -> EXE;
            case "ZIP" -> ZIP;
            default -> new byte[0];
        };
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.ISO_8859_1);
    }
}
