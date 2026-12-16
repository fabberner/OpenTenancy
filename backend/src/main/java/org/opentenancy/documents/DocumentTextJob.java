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
 * Reads the text of new documents every minute (requirement 167): each organization in turn, a batch at a time, until
 * nothing is waiting or the run has taken {@link #BUDGET}. The documents of an update are processed the same way.
 */
@Component
class DocumentTextJob {

    static final Duration BUDGET = Duration.ofSeconds(45);

    private static final Logger LOG = LoggerFactory.getLogger(DocumentTextJob.class);

    private final DocumentTextService texts;
    private final DSLContext dsl;

    DocumentTextJob(DocumentTextService texts, DSLContext dsl) {
        this.texts = texts;
        this.dsl = dsl;
    }

    @Scheduled(cron = "${app.document-text.cron:15 * * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "document-text")
    void scheduled() {
        LogContext.job("document-text", this::run);
    }

    /** Returns the number of documents processed. */
    int run() {
        Instant end = Instant.now().plus(BUDGET);
        int processed = 0;
        for (long organizationId : dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1)) {
            try {
                int batch;
                do {
                    batch = TenantContext.callWithTenant(organizationId, texts::processPending);
                    processed += batch;
                } while (batch == DocumentTextService.BATCH && Instant.now().isBefore(end));
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Reading document texts failed for organization {}", organizationId, e);
            }
            if (!Instant.now().isBefore(end)) {
                break;
            }
        }
        return processed;
    }
}
