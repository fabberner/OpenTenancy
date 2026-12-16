package org.opentenancy.documents;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * File types that can be stored (requirement 005). The type is detected from the first bytes of the content and must
 * match the file extension, so a renamed file of another type is rejected.
 */
enum FileType {
    PDF("application/pdf", Set.of("pdf")),
    JPEG("image/jpeg", Set.of("jpg", "jpeg")),
    PNG("image/png", Set.of("png")),
    WEBP("image/webp", Set.of("webp")),
    HEIC("image/heic", Set.of("heic", "heif")),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", Set.of("docx")),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Set.of("xlsx")),
    /** An email as RFC 822 message; only for notes of the category CORRESPONDENCE (requirement 093). */
    EML("message/rfc822", Set.of("eml")),
    /** An XML file; only e-invoices of the category BILL (requirement 182). Always served as download. */
    XML("application/xml", Set.of("xml"));

    /** Number of leading bytes needed for the detection. */
    static final int HEADER_LENGTH = 16;

    private static final byte[] PDF_MAGIC = ascii("%PDF-");
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] ZIP_MAGIC = {'P', 'K', 3, 4};
    private static final List<String> HEIF_BRANDS = List.of("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1",
            "msf1");

    private final String mimeType;
    private final Set<String> extensions;

    FileType(String mimeType, Set<String> extensions) {
        this.mimeType = mimeType;
        this.extensions = extensions;
    }

    String mimeType() {
        return mimeType;
    }

    /** The type for the file name and its first bytes, or empty if the type is not allowed or they do not match. */
    static Optional<FileType> detect(String fileName, byte[] header) {
        String extension = extension(fileName);
        return Arrays.stream(values())
                .filter(type -> type.extensions.contains(extension) && type.matches(header))
                .findFirst();
    }

    /** The type of the content alone, ignoring the name – for photos whose name may not fit (requirement 027). */
    static Optional<FileType> sniff(byte[] header) {
        return Arrays.stream(values()).filter(type -> type.matches(header)).findFirst();
    }

    /** The usual extension of the type. */
    String extension() {
        return switch (this) {
            case JPEG -> "jpg";
            case HEIC -> "heic";
            default -> name().toLowerCase(Locale.ROOT);
        };
    }

    private boolean matches(byte[] header) {
        return switch (this) {
            case PDF -> startsWith(header, 0, PDF_MAGIC);
            case JPEG -> startsWith(header, 0, JPEG_MAGIC);
            case PNG -> startsWith(header, 0, PNG_MAGIC);
            case WEBP -> startsWith(header, 0, ascii("RIFF")) && startsWith(header, 8, ascii("WEBP"));
            case HEIC -> startsWith(header, 4, ascii("ftyp")) && header.length >= 12
                    && HEIF_BRANDS.contains(new String(header, 8, 4, StandardCharsets.US_ASCII));
            // Office Open XML files are ZIP archives; their inner structure is not inspected.
            case DOCX, XLSX -> startsWith(header, 0, ZIP_MAGIC);
            case EML -> startsWithHeaderField(header);
            case XML -> startsWithXml(header);
        };
    }

    /** "<" after an optional byte order mark and white space. */
    private static boolean startsWithXml(byte[] header) {
        int i = startsWith(header, 0, new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}) ? 3 : 0;
        while (i < header.length && Character.isWhitespace(header[i])) {
            i++;
        }
        return i < header.length && header[i] == '<';
    }

    /** A mail header field such as "Received:" or "From:" at the start: letters, digits and "-", then ":". */
    private static boolean startsWithHeaderField(byte[] header) {
        int i = 0;
        while (i < header.length && (Character.isLetterOrDigit(header[i]) || header[i] == '-')) {
            i++;
        }
        return i > 0 && i < header.length && header[i] == ':';
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] header, int offset, byte[] expected) {
        if (header.length < offset + expected.length) {
            return false;
        }
        return Arrays.equals(header, offset, offset + expected.length, expected, 0, expected.length);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
