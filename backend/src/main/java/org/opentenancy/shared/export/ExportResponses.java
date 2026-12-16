package org.opentenancy.shared.export;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Locale;

import org.opentenancy.shared.api.FieldValidationException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** The HTTP answer of an export: the file with its name, e.g. {@code rent-roll_2026-11-28.xlsx}. */
public final class ExportResponses {

    private ExportResponses() {
    }

    /** "de" or "en"; anything else is German, the default language (requirement 057). */
    public static Locale locale(String language) {
        return "en".equals(language) ? Locale.ENGLISH : Locale.GERMAN;
    }

    /** Refuses exports above {@link ExportTable#MAX_ROWS} rows. */
    public static void requireRows(long rows) {
        if (rows > ExportTable.MAX_ROWS) {
            throw new FieldValidationException("filter", "TooManyRows");
        }
    }

    public static ResponseEntity<byte[]> file(ExportTable table, ExportFormat format, Locale locale, String name,
            LocalDate today) {
        requireRows(table.rows().size());
        byte[] content = ExportWriter.write(table, format, locale);
        String fileName = name + "_" + today + "." + format.extension();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(format.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(fileName, StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(content);
    }
}
