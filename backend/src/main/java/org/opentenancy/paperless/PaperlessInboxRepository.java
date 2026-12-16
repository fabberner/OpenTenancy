package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.PAPERLESS_ASSIGNMENT;
import static org.opentenancy.jooq.Tables.PAPERLESS_FILING;
import static org.opentenancy.jooq.Tables.PAPERLESS_INBOX_STATE;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.opentenancy.documents.DocumentCategory;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * What happened to Paperless-ngx documents in the bound organization (requirement 164): filings, the learned
 * assignments of correspondents and document types, and the state of the inbox job.
 */
@Repository
class PaperlessInboxRepository {

    enum Outcome {
        FILED,
        IGNORED
    }

    /** A Paperless document filed or ignored before. */
    record Filing(long paperlessDocumentId, Outcome outcome, Long documentId, Long billId, boolean tagsUpdated,
            Instant at) {
    }

    /** The state of the job: last successful fetch, last problem and the newest document notified. */
    record InboxState(Instant lastFetchAt, String lastProblem, Long lastNotifiedDocumentId) {

        static final InboxState NONE = new InboxState(null, null, null);
    }

    /** A property as the suggestions see it: name and street with house number. */
    record PropertyName(long id, String name, String street) {
    }

    private final DSLContext dsl;

    PaperlessInboxRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Map<Long, Filing> filings(Collection<Long> paperlessDocumentIds) {
        return dsl.selectFrom(PAPERLESS_FILING).where(PAPERLESS_FILING.PAPERLESS_DOCUMENT_ID.in(paperlessDocumentIds))
                .fetch(r -> new Filing(r.getPaperlessDocumentId(), Outcome.valueOf(r.getOutcome()), r.getDocumentId(),
                        r.getBillId(), r.getTagsUpdated(), r.getUpdatedAt().toInstant()))
                .stream().collect(Collectors.toMap(Filing::paperlessDocumentId, f -> f));
    }

    Optional<Filing> filing(long paperlessDocumentId) {
        return Optional.ofNullable(filings(List.of(paperlessDocumentId)).get(paperlessDocumentId));
    }

    /**
     * Records the outcome of a document handled for the first time; the unique key makes a concurrent second filing
     * of the same document fail.
     */
    void insert(long paperlessDocumentId, Outcome outcome, String title, Long documentId, Long billId) {
        dsl.insertInto(PAPERLESS_FILING)
                .set(PAPERLESS_FILING.PAPERLESS_DOCUMENT_ID, paperlessDocumentId)
                .set(PAPERLESS_FILING.OUTCOME, outcome.name())
                .set(PAPERLESS_FILING.TITLE, title)
                .set(PAPERLESS_FILING.DOCUMENT_ID, documentId)
                .set(PAPERLESS_FILING.BILL_ID, billId)
                .set(PAPERLESS_FILING.TAGS_UPDATED, false)
                .execute();
    }

    /** Replaces the outcome of a document handled before (filed again after confirming, or ignored now). */
    void update(long paperlessDocumentId, Outcome outcome, String title, Long documentId, Long billId) {
        dsl.update(PAPERLESS_FILING)
                .set(PAPERLESS_FILING.OUTCOME, outcome.name())
                .set(PAPERLESS_FILING.TITLE, title)
                .set(PAPERLESS_FILING.DOCUMENT_ID, documentId)
                .set(PAPERLESS_FILING.BILL_ID, billId)
                .set(PAPERLESS_FILING.TAGS_UPDATED, false)
                .where(PAPERLESS_FILING.PAPERLESS_DOCUMENT_ID.eq(paperlessDocumentId))
                .execute();
    }

    void tagsUpdated(long paperlessDocumentId) {
        dsl.update(PAPERLESS_FILING).set(PAPERLESS_FILING.TAGS_UPDATED, true)
                .where(PAPERLESS_FILING.PAPERLESS_DOCUMENT_ID.eq(paperlessDocumentId)).execute();
    }

    /** The contact assigned to a Paperless correspondent. */
    Map<Long, Long> correspondentContacts() {
        return dsl.select(PAPERLESS_ASSIGNMENT.PAPERLESS_ID, PAPERLESS_ASSIGNMENT.CONTACT_ID).from(PAPERLESS_ASSIGNMENT)
                .where(PAPERLESS_ASSIGNMENT.KIND.eq("CORRESPONDENT"))
                .fetchMap(PAPERLESS_ASSIGNMENT.PAPERLESS_ID, PAPERLESS_ASSIGNMENT.CONTACT_ID);
    }

    /** The category assigned to a Paperless document type. */
    Map<Long, DocumentCategory> documentTypeCategories() {
        return dsl.select(PAPERLESS_ASSIGNMENT.PAPERLESS_ID, PAPERLESS_ASSIGNMENT.CATEGORY).from(PAPERLESS_ASSIGNMENT)
                .where(PAPERLESS_ASSIGNMENT.KIND.eq("DOCUMENT_TYPE"))
                .fetch().stream().collect(Collectors.toMap(Record2::value1,
                        r -> DocumentCategory.valueOf(r.value2()), (a, b) -> a));
    }

    void assignCorrespondent(long correspondentId, long contactId) {
        dsl.insertInto(PAPERLESS_ASSIGNMENT)
                .set(PAPERLESS_ASSIGNMENT.KIND, "CORRESPONDENT")
                .set(PAPERLESS_ASSIGNMENT.PAPERLESS_ID, correspondentId)
                .set(PAPERLESS_ASSIGNMENT.CONTACT_ID, contactId)
                .onConflict(PAPERLESS_ASSIGNMENT.TENANT_ID, PAPERLESS_ASSIGNMENT.KIND, PAPERLESS_ASSIGNMENT.PAPERLESS_ID)
                .doUpdate().set(PAPERLESS_ASSIGNMENT.CONTACT_ID, contactId)
                .where(PAPERLESS_ASSIGNMENT.CONTACT_ID.ne(contactId))
                .execute();
    }

    void assignDocumentType(long documentTypeId, DocumentCategory category) {
        dsl.insertInto(PAPERLESS_ASSIGNMENT)
                .set(PAPERLESS_ASSIGNMENT.KIND, "DOCUMENT_TYPE")
                .set(PAPERLESS_ASSIGNMENT.PAPERLESS_ID, documentTypeId)
                .set(PAPERLESS_ASSIGNMENT.CATEGORY, category.name())
                .onConflict(PAPERLESS_ASSIGNMENT.TENANT_ID, PAPERLESS_ASSIGNMENT.KIND, PAPERLESS_ASSIGNMENT.PAPERLESS_ID)
                .doUpdate().set(PAPERLESS_ASSIGNMENT.CATEGORY, category.name())
                .where(PAPERLESS_ASSIGNMENT.CATEGORY.ne(category.name()))
                .execute();
    }

    /** Display names of contacts (may be personal data). */
    Map<Long, String> contactNames(Collection<Long> ids) {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.in(ids))
                .fetchMap(CONTACT.ID, CONTACT.DISPLAY_NAME);
    }

    /** The properties that are not archived, for the suggestion from Paperless tags. */
    List<PropertyName> properties() {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER).from(PROPERTY)
                .where(PROPERTY.ARCHIVED_AT.isNull())
                .fetch(r -> new PropertyName(r.value1(), r.value2(),
                        r.value3() == null ? null : (r.value3() + (r.value4() == null ? "" : " " + r.value4()))));
    }

    InboxState state() {
        return dsl.selectFrom(PAPERLESS_INBOX_STATE).fetchOptional()
                .map(r -> new InboxState(instant(r.getLastFetchAt()), r.getLastProblem(),
                        r.getLastNotifiedDocumentId()))
                .orElse(InboxState.NONE);
    }

    /** Records a fetch: successful (problem null) or not; the newest notified document only when given. */
    void fetched(Instant at, String problem, Long lastNotifiedDocumentId) {
        var insert = dsl.insertInto(PAPERLESS_INBOX_STATE)
                .set(PAPERLESS_INBOX_STATE.LAST_PROBLEM, problem)
                .set(PAPERLESS_INBOX_STATE.LAST_NOTIFIED_DOCUMENT_ID, lastNotifiedDocumentId);
        if (problem == null) {
            insert = insert.set(PAPERLESS_INBOX_STATE.LAST_FETCH_AT, at.atOffset(ZoneOffset.UTC));
        }
        var update = insert.onConflict(PAPERLESS_INBOX_STATE.TENANT_ID).doUpdate()
                .set(PAPERLESS_INBOX_STATE.LAST_PROBLEM, problem);
        if (problem == null) {
            update = update.set(PAPERLESS_INBOX_STATE.LAST_FETCH_AT, at.atOffset(ZoneOffset.UTC));
        }
        if (lastNotifiedDocumentId != null) {
            update = update.set(PAPERLESS_INBOX_STATE.LAST_NOTIFIED_DOCUMENT_ID, lastNotifiedDocumentId);
        }
        update.execute();
    }

    /** The organizations with a Paperless connection (the job binds each in turn). */
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
