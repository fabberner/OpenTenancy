package org.opentenancy.shared.export;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

import org.opentenancy.shared.api.PageQuery;
import org.springframework.context.MessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Helps list controllers to export what the list shows (requirement 069): the query with all rows, the texts of the
 * export in the user's language, and the file with its audit entry.
 */
@Component
public class Exports {

    private final ExportLog log;
    private final MessageSource messages;
    private final Clock clock;

    Exports(ExportLog log, MessageSource messages, Clock clock) {
        this.log = log;
        this.messages = messages;
        this.clock = clock;
    }

    /** The list query of the screen without paging: one more row than allowed, to detect too large exports. */
    public static PageQuery allRows(PageQuery query) {
        return new PageQuery(0, ExportTable.MAX_ROWS + 1, query.sort(), query.q());
    }

    public String text(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** A table builder with the title of the list and the date of the export. */
    public ExportTable.Builder table(String kind, Locale locale) {
        return ExportTable.builder(text("export.list." + kind, locale))
                .filter(text("export.filter.date", locale) + ": " + today());
    }

    /** The file of the table; the export is recorded for the audit log first. */
    public ResponseEntity<byte[]> file(String kind, ExportTable table, ExportFormat format, Locale locale,
            String fileName, String filters) {
        ExportResponses.requireRows(table.rows().size());
        log.record(kind, format, filters, table.rows().size());
        return ExportResponses.file(table, format, locale, fileName, today());
    }
}
