package org.opentenancy.documents;

import java.time.Duration;
import java.time.Instant;

import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Recognizes the text of scans and photos every minute (requirement 168, decision 447): one document at a time, each
 * organization in turn, until nothing waits or the run has taken {@link #BUDGET}. Separate from the text layer job,
 * so a long recognition never delays the text of PDFs.
 */
@Component
class DocumentOcrJob {

    static final Duration BUDGET = Duration.ofSeconds(50);

    private static final Logger LOG = LoggerFactory.getLogger(DocumentOcrJob.class);

    private final DocumentTextService texts;
    private final DSLContext dsl;

    DocumentOcrJob(DocumentTextService texts, DSLContext dsl) {
        this.texts = texts;
        this.dsl = dsl;
    }

    @Scheduled(cron = "${app.document-ocr.cron:45 * * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "document-ocr")
    void scheduled() {
        LogContext.job("document-ocr", this::run);
    }

    /** Returns the number of documents recognized. */
    int run() {
        Instant end = Instant.now().plus(BUDGET);
        int recognized = 0;
        for (long organizationId : dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1)) {
            try {
                recognized += TenantContext.callWithTenant(organizationId, () -> texts.recognizePending(end));
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Text recognition failed for organization {}", organizationId, e);
            }
            if (!Instant.now().isBefore(end)) {
                break;
            }
        }
        return recognized;
    }
}
