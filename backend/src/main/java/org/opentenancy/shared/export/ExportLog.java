package org.opentenancy.shared.export;

import static org.opentenancy.jooq.Tables.REPORT_EXPORT;

import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

/**
 * Records every export for the audit log (requirement 069, decision 224): kind, format, filters and number of rows,
 * never the content. Requires the tenant to be bound.
 */
@Component
public class ExportLog {

    private final DSLContext dsl;

    ExportLog(DSLContext dsl) {
        this.dsl = dsl;
    }

    public void record(String kind, ExportFormat format, String filters, int rows) {
        dsl.insertInto(REPORT_EXPORT)
                .set(REPORT_EXPORT.KIND, kind)
                .set(REPORT_EXPORT.FORMAT, format.name())
                .set(REPORT_EXPORT.FILTERS, filters == null || filters.length() <= 500 ? filters
                        : filters.substring(0, 500))
                .set(REPORT_EXPORT.ROW_COUNT, rows)
                .execute();
    }
}
