package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.DOCUMENT_TEXT;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** The text of the documents and its processing (requirements 167, 168; table {@code document_text}). */
@Repository
class DocumentTextRepository {

    /** Characters of text stored per document; the rest is cut off (requirement 167). */
    static final int MAX_CHARACTERS = 1_000_000;

    /** Where a text came from. */
    enum Source {
        TEXT_LAYER,
        OCR
    }

    /** A document whose text is read next: the stored file and its type. */
    record Pending(long documentId, String storageKey, String mimeType, int attempts, Integer pages) {
    }

    /** The text of a document as shown at the document; the content is personal data. */
    record Text(DocumentTextStatus status, Source source, String content, Integer pages, String problem,
            Instant processedAt) {

        @Override
        public String toString() {
            return "Text[status=" + status + ", redacted]";
        }
    }

    /** How many documents of the organization are in which state (for the organization settings). */
    record Progress(int total, int done, int working, int failed, int skipped) {
    }

    private final DSLContext dsl;

    DocumentTextRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The row of a new document; nothing if it has one already. */
    void create(long documentId, DocumentTextStatus status) {
        dsl.insertInto(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.DOCUMENT_ID, documentId)
                .set(DOCUMENT_TEXT.STATUS, status.name())
                .onConflict(DOCUMENT_TEXT.DOCUMENT_ID).doNothing()
                .execute();
    }

    /**
     * Rows for documents that have none, e.g. documents of an import (requirement 151) or of an older installation;
     * returns how many were created. Planned anew each time: the job runs it for one organization after the other, and
     * the plan PostgreSQL keeps for a small organization compares every document with every text in a large one.
     */
    int createMissing() {
        var readable = DOCUMENT.CATEGORY.ne(DocumentCategory.PICTURE.name())
                .and(DOCUMENT.MIME_TYPE.in("application/pdf", "image/jpeg", "image/png", "image/webp"));
        return dsl.transactionResult(tx -> {
            tx.dsl().execute("SET LOCAL plan_cache_mode = force_custom_plan");
            return tx.dsl().insertInto(DOCUMENT_TEXT, DOCUMENT_TEXT.DOCUMENT_ID, DOCUMENT_TEXT.STATUS)
                    .select(DSL.select(DOCUMENT.ID, DSL.when(readable, DocumentTextStatus.PENDING.name())
                                    .otherwise(DocumentTextStatus.SKIPPED.name()))
                            .from(DOCUMENT)
                            .whereNotExists(DSL.selectOne().from(DOCUMENT_TEXT)
                                    .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(DOCUMENT.ID))))
                    .onConflict(DOCUMENT_TEXT.DOCUMENT_ID).doNothing()
                    .execute();
        });
    }

    /** The oldest documents in the status, at most {@code limit}. */
    List<Pending> next(DocumentTextStatus status, int limit) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.STORAGE_KEY, DOCUMENT.MIME_TYPE, DOCUMENT_TEXT.ATTEMPTS,
                        DOCUMENT_TEXT.PAGES)
                .from(DOCUMENT_TEXT).join(DOCUMENT).on(DOCUMENT.ID.eq(DOCUMENT_TEXT.DOCUMENT_ID))
                .where(DOCUMENT_TEXT.STATUS.eq(status.name()))
                .orderBy(DOCUMENT_TEXT.DOCUMENT_ID)
                .limit(limit)
                .fetch(r -> new Pending(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    /** Recognition that did not finish (e.g. the backend restarted): waiting again after {@code age}. */
    int releaseStale(Instant before) {
        return dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, DocumentTextStatus.OCR_PENDING.name())
                .where(DOCUMENT_TEXT.STATUS.eq(DocumentTextStatus.OCR_RUNNING.name()),
                        DOCUMENT_TEXT.UPDATED_AT.lt(before.atOffset(ZoneOffset.UTC)))
                .execute();
    }

    /**
     * Text recognition was switched off: documents waiting for it keep what their text layer had (decision 446).
     * Returns how many were finished.
     */
    int finishWithoutOcr(Instant now) {
        return dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, DocumentTextStatus.DONE.name())
                .set(DOCUMENT_TEXT.PROCESSED_AT, now.atOffset(ZoneOffset.UTC))
                .where(DOCUMENT_TEXT.STATUS.in(DocumentTextStatus.OCR_PENDING.name(),
                        DocumentTextStatus.OCR_RUNNING.name()))
                .execute();
    }

    /** Stores the text; the status becomes DONE. */
    void done(long documentId, Source source, String content, Integer pages, Instant now) {
        dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, DocumentTextStatus.DONE.name())
                .set(DOCUMENT_TEXT.SOURCE, source == null ? null : source.name())
                .set(DOCUMENT_TEXT.CONTENT, cut(content))
                .set(DOCUMENT_TEXT.PAGES, pages)
                .setNull(DOCUMENT_TEXT.PROBLEM)
                .set(DOCUMENT_TEXT.PROCESSED_AT, now.atOffset(ZoneOffset.UTC))
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId))
                .execute();
    }

    /** No usable text layer: keeps what was read and waits for text recognition. */
    void awaitOcr(long documentId, String textLayer, Integer pages) {
        dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, DocumentTextStatus.OCR_PENDING.name())
                .set(DOCUMENT_TEXT.SOURCE, textLayer == null || textLayer.isBlank() ? null : Source.TEXT_LAYER.name())
                .set(DOCUMENT_TEXT.CONTENT, cut(textLayer))
                .set(DOCUMENT_TEXT.PAGES, pages)
                .set(DOCUMENT_TEXT.ATTEMPTS, 0)
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId))
                .execute();
    }

    /** Sets the status (e.g. OCR_RUNNING), only if the document is still in {@code from}; false otherwise. */
    boolean move(long documentId, DocumentTextStatus from, DocumentTextStatus to) {
        return dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, to.name())
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId), DOCUMENT_TEXT.STATUS.eq(from.name()))
                .execute() == 1;
    }

    /**
     * One more failed attempt: back to {@code retry} while attempts are left, FAILED with the problem after
     * {@code maxAttempts}.
     */
    void failed(long documentId, DocumentTextStatus retry, String problem, int maxAttempts, Instant now) {
        dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.ATTEMPTS, DOCUMENT_TEXT.ATTEMPTS.plus(1))
                .set(DOCUMENT_TEXT.STATUS, DSL.when(DOCUMENT_TEXT.ATTEMPTS.plus(1).ge(maxAttempts),
                        DocumentTextStatus.FAILED.name()).otherwise(retry.name()))
                .set(DOCUMENT_TEXT.PROBLEM, problem)
                .set(DOCUMENT_TEXT.PROCESSED_AT, now.atOffset(ZoneOffset.UTC))
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId))
                .execute();
    }

    /** "Try again" of a failed document: read from the start. False if it is not FAILED. */
    boolean retry(long documentId) {
        return dsl.update(DOCUMENT_TEXT)
                .set(DOCUMENT_TEXT.STATUS, DocumentTextStatus.PENDING.name())
                .set(DOCUMENT_TEXT.ATTEMPTS, 0)
                .setNull(DOCUMENT_TEXT.PROBLEM)
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId),
                        DOCUMENT_TEXT.STATUS.eq(DocumentTextStatus.FAILED.name()))
                .execute() == 1;
    }

    Optional<Text> find(long documentId) {
        return dsl.select(DOCUMENT_TEXT.STATUS, DOCUMENT_TEXT.SOURCE, DOCUMENT_TEXT.CONTENT, DOCUMENT_TEXT.PAGES,
                        DOCUMENT_TEXT.PROBLEM, DOCUMENT_TEXT.PROCESSED_AT)
                .from(DOCUMENT_TEXT)
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId))
                .fetchOptional(r -> new Text(DocumentTextStatus.valueOf(r.value1()),
                        r.value2() == null ? null : Source.valueOf(r.value2()), r.value3(), r.value4(), r.value5(),
                        r.value6() == null ? null : r.value6().toInstant()));
    }

    Progress progress() {
        Map<String, Integer> counts = dsl.select(DOCUMENT_TEXT.STATUS, DSL.count())
                .from(DOCUMENT_TEXT)
                .groupBy(DOCUMENT_TEXT.STATUS)
                .fetchMap(Record2::value1, Record2::value2);
        int done = counts.getOrDefault(DocumentTextStatus.DONE.name(), 0);
        int working = counts.getOrDefault(DocumentTextStatus.PENDING.name(), 0)
                + counts.getOrDefault(DocumentTextStatus.OCR_PENDING.name(), 0)
                + counts.getOrDefault(DocumentTextStatus.OCR_RUNNING.name(), 0);
        int failed = counts.getOrDefault(DocumentTextStatus.FAILED.name(), 0);
        int skipped = counts.getOrDefault(DocumentTextStatus.SKIPPED.name(), 0);
        return new Progress(done + working + failed + skipped, done, working, failed, skipped);
    }

    private static String cut(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        // PostgreSQL text cannot hold NUL characters, which some PDFs produce.
        String clean = text.replace("\u0000", "");
        return clean.length() > MAX_CHARACTERS ? clean.substring(0, MAX_CHARACTERS) : clean;
    }
}
