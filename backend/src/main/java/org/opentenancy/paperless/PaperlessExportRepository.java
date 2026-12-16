package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PAPERLESS_ASSIGNMENT;
import static org.opentenancy.jooq.Tables.PAPERLESS_EXPORT;
import static org.opentenancy.jooq.Tables.PAPERLESS_EXPORT_ITEM;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Exports of documents to Paperless-ngx and their items (requirement 169; tables {@code paperless_export*}). */
@Repository
class PaperlessExportRepository {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Berlin");

    /** States of an item. */
    enum ItemStatus {
        OPEN,
        SENDING,
        SENT,
        FAILED,
        SKIPPED
    }

    /** A document that may be sent, with what decides whether it is skipped or needs a warning. */
    record Candidate(long documentId, String category, Long contactId, Long leaseId, Long portalRequestId,
            Long paperlessDocumentId, boolean queued) {
    }

    /** The filter of a bulk export (decision 449); every part optional. */
    record Filter(Long propertyId, String category, LocalDate from, LocalDate to) {
    }

    /** An item to send with what the upload needs; names can contain personal data. */
    record Item(long id, long exportId, long documentId, String status, String taskId, int attempts,
            Instant updatedAt) {
    }

    /** What is sent along with a document: its title, date, property and the contact it concerns. */
    record Metadata(String description, String fileName, String category, Instant createdAt, String propertyName,
            Long contactId, String contactName, String invoiceNumber, BigDecimal grossAmount) {

        @Override
        public String toString() {
            return "Metadata[category=" + category + ", redacted]";
        }
    }

    /** The counts of an export. */
    record Progress(long id, boolean bulk, int total, int open, int sent, int failed, int skipped,
            Instant finishedAt) {
    }

    /** A failed item for the details of an export. */
    record Failure(long documentId, String fileName, String problem) {

        @Override
        public String toString() {
            return "Failure[documentId=" + documentId + ", redacted]";
        }
    }

    private final DSLContext dsl;

    PaperlessExportRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The documents with these IDs that the organization has (row-level security). */
    List<Candidate> candidates(Collection<Long> documentIds) {
        return candidates(DOCUMENT.ID.in(documentIds));
    }

    /** The documents of a bulk export: like the document list, without attachments of portal requests. */
    List<Candidate> candidates(Filter filter) {
        Field<Long> effectiveProperty = DSL.coalesce(DOCUMENT.PROPERTY_ID,
                DSL.field(DSL.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(DOCUMENT.LEASE_ID))),
                DSL.field(DSL.select(TICKET.PROPERTY_ID).from(TICKET).where(TICKET.ID.eq(DOCUMENT.TICKET_ID))));
        List<Condition> conditions = new ArrayList<>();
        conditions.add(DOCUMENT.PORTAL_REQUEST_ID.isNull());
        if (filter.propertyId() != null) {
            conditions.add(effectiveProperty.eq(filter.propertyId()));
        }
        if (filter.category() != null) {
            conditions.add(DOCUMENT.CATEGORY.eq(filter.category()));
        }
        if (filter.from() != null) {
            conditions.add(DOCUMENT.CREATED_AT.ge(filter.from().atStartOfDay(BUSINESS_ZONE).toOffsetDateTime()));
        }
        if (filter.to() != null) {
            conditions.add(DOCUMENT.CREATED_AT.lt(filter.to().plusDays(1).atStartOfDay(BUSINESS_ZONE)
                    .toOffsetDateTime()));
        }
        return candidates(DSL.and(conditions));
    }

    private List<Candidate> candidates(Condition condition) {
        Field<Boolean> queued = DSL.field(DSL.exists(DSL.selectOne().from(PAPERLESS_EXPORT_ITEM)
                .where(PAPERLESS_EXPORT_ITEM.DOCUMENT_ID.eq(DOCUMENT.ID),
                        PAPERLESS_EXPORT_ITEM.STATUS.in(ItemStatus.OPEN.name(), ItemStatus.SENDING.name()))));
        return dsl.select(DOCUMENT.ID, DOCUMENT.CATEGORY, DOCUMENT.CONTACT_ID, DOCUMENT.LEASE_ID,
                        DOCUMENT.PORTAL_REQUEST_ID, DOCUMENT.PAPERLESS_DOCUMENT_ID, queued)
                .from(DOCUMENT)
                .where(condition)
                .orderBy(DOCUMENT.ID)
                .fetch(r -> new Candidate(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        Boolean.TRUE.equals(r.value7())));
    }

    long createExport(boolean bulk, int total) {
        return dsl.insertInto(PAPERLESS_EXPORT)
                .set(PAPERLESS_EXPORT.BULK, bulk)
                .set(PAPERLESS_EXPORT.TOTAL, total)
                .returning(PAPERLESS_EXPORT.ID)
                .fetchSingle(PAPERLESS_EXPORT.ID);
    }

    void addItem(long exportId, long documentId, ItemStatus status, String skipReason) {
        dsl.insertInto(PAPERLESS_EXPORT_ITEM)
                .set(PAPERLESS_EXPORT_ITEM.EXPORT_ID, exportId)
                .set(PAPERLESS_EXPORT_ITEM.DOCUMENT_ID, documentId)
                .set(PAPERLESS_EXPORT_ITEM.STATUS, status.name())
                .set(PAPERLESS_EXPORT_ITEM.SKIP_REASON, skipReason)
                .execute();
    }

    /** The oldest item in the status, of any export of the organization. */
    Optional<Item> next(ItemStatus status) {
        return next(status, List.of());
    }

    /** As above, without the items {@code except} (e.g. those that failed in this run). */
    Optional<Item> next(ItemStatus status, Collection<Long> except) {
        return dsl.select(PAPERLESS_EXPORT_ITEM.ID, PAPERLESS_EXPORT_ITEM.EXPORT_ID, PAPERLESS_EXPORT_ITEM.DOCUMENT_ID,
                        PAPERLESS_EXPORT_ITEM.STATUS, PAPERLESS_EXPORT_ITEM.TASK_ID, PAPERLESS_EXPORT_ITEM.ATTEMPTS,
                        PAPERLESS_EXPORT_ITEM.UPDATED_AT)
                .from(PAPERLESS_EXPORT_ITEM)
                .where(PAPERLESS_EXPORT_ITEM.STATUS.eq(status.name()), except.isEmpty() ? DSL.noCondition()
                        : PAPERLESS_EXPORT_ITEM.ID.notIn(except))
                .orderBy(PAPERLESS_EXPORT_ITEM.ID)
                .limit(1)
                .fetchOptional(r -> new Item(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7().toInstant()));
    }

    void sending(long itemId, String taskId) {
        dsl.update(PAPERLESS_EXPORT_ITEM)
                .set(PAPERLESS_EXPORT_ITEM.STATUS, ItemStatus.SENDING.name())
                .set(PAPERLESS_EXPORT_ITEM.TASK_ID, taskId)
                .where(PAPERLESS_EXPORT_ITEM.ID.eq(itemId))
                .execute();
    }

    void sent(long itemId, long paperlessDocumentId) {
        dsl.update(PAPERLESS_EXPORT_ITEM)
                .set(PAPERLESS_EXPORT_ITEM.STATUS, ItemStatus.SENT.name())
                .set(PAPERLESS_EXPORT_ITEM.PAPERLESS_DOCUMENT_ID, paperlessDocumentId)
                .setNull(PAPERLESS_EXPORT_ITEM.PROBLEM)
                .where(PAPERLESS_EXPORT_ITEM.ID.eq(itemId))
                .execute();
    }

    /** One more failed attempt: open again while attempts are left, FAILED after {@code maxAttempts}. */
    void failed(long itemId, String problem, int maxAttempts) {
        dsl.update(PAPERLESS_EXPORT_ITEM)
                .set(PAPERLESS_EXPORT_ITEM.ATTEMPTS, PAPERLESS_EXPORT_ITEM.ATTEMPTS.plus(1))
                .set(PAPERLESS_EXPORT_ITEM.STATUS, DSL.when(PAPERLESS_EXPORT_ITEM.ATTEMPTS.plus(1).ge(maxAttempts),
                        ItemStatus.FAILED.name()).otherwise(ItemStatus.OPEN.name()))
                .set(PAPERLESS_EXPORT_ITEM.PROBLEM, problem)
                .setNull(PAPERLESS_EXPORT_ITEM.TASK_ID)
                .where(PAPERLESS_EXPORT_ITEM.ID.eq(itemId))
                .execute();
    }

    /** "Try again": failed items of the export are open again; the export is not finished any more. */
    int retry(long exportId) {
        int reopened = dsl.update(PAPERLESS_EXPORT_ITEM)
                .set(PAPERLESS_EXPORT_ITEM.STATUS, ItemStatus.OPEN.name())
                .set(PAPERLESS_EXPORT_ITEM.ATTEMPTS, 0)
                .where(PAPERLESS_EXPORT_ITEM.EXPORT_ID.eq(exportId),
                        PAPERLESS_EXPORT_ITEM.STATUS.eq(ItemStatus.FAILED.name()))
                .execute();
        if (reopened > 0) {
            dsl.update(PAPERLESS_EXPORT).setNull(PAPERLESS_EXPORT.FINISHED_AT)
                    .where(PAPERLESS_EXPORT.ID.eq(exportId)).execute();
        }
        return reopened;
    }

    /** Marks the exports finished whose items are all done. */
    void finishDone(Instant now) {
        dsl.update(PAPERLESS_EXPORT)
                .set(PAPERLESS_EXPORT.FINISHED_AT, now.atOffset(ZoneOffset.UTC))
                .where(PAPERLESS_EXPORT.FINISHED_AT.isNull(), DSL.notExists(DSL.selectOne().from(PAPERLESS_EXPORT_ITEM)
                        .where(PAPERLESS_EXPORT_ITEM.EXPORT_ID.eq(PAPERLESS_EXPORT.ID), PAPERLESS_EXPORT_ITEM.STATUS
                                .in(ItemStatus.OPEN.name(), ItemStatus.SENDING.name()))))
                .execute();
    }

    Optional<Progress> progress(long exportId) {
        return dsl.select(PAPERLESS_EXPORT.ID, PAPERLESS_EXPORT.BULK, PAPERLESS_EXPORT.TOTAL,
                        PAPERLESS_EXPORT.FINISHED_AT)
                .from(PAPERLESS_EXPORT).where(PAPERLESS_EXPORT.ID.eq(exportId))
                .fetchOptional(r -> progress(r.value1(), r.value2(), r.value3(),
                        r.value4() == null ? null : r.value4().toInstant()));
    }

    /** The newest export that is still running, or that finished in the last {@code minutes} (for the banner). */
    Optional<Long> current(Instant finishedAfter) {
        return dsl.select(PAPERLESS_EXPORT.ID).from(PAPERLESS_EXPORT)
                .where(PAPERLESS_EXPORT.FINISHED_AT.isNull()
                        .or(PAPERLESS_EXPORT.FINISHED_AT.gt(finishedAfter.atOffset(ZoneOffset.UTC))))
                .orderBy(PAPERLESS_EXPORT.ID.desc()).limit(1).fetchOptional(PAPERLESS_EXPORT.ID);
    }

    private Progress progress(long id, boolean bulk, int total, Instant finishedAt) {
        Map<String, Integer> counts = dsl.select(PAPERLESS_EXPORT_ITEM.STATUS, DSL.count())
                .from(PAPERLESS_EXPORT_ITEM).where(PAPERLESS_EXPORT_ITEM.EXPORT_ID.eq(id))
                .groupBy(PAPERLESS_EXPORT_ITEM.STATUS)
                .fetchMap(Record2::value1, Record2::value2);
        return new Progress(id, bulk, total,
                counts.getOrDefault(ItemStatus.OPEN.name(), 0) + counts.getOrDefault(ItemStatus.SENDING.name(), 0),
                counts.getOrDefault(ItemStatus.SENT.name(), 0), counts.getOrDefault(ItemStatus.FAILED.name(), 0),
                counts.getOrDefault(ItemStatus.SKIPPED.name(), 0), finishedAt);
    }

    List<Failure> failures(long exportId) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, PAPERLESS_EXPORT_ITEM.PROBLEM)
                .from(PAPERLESS_EXPORT_ITEM).join(DOCUMENT).on(DOCUMENT.ID.eq(PAPERLESS_EXPORT_ITEM.DOCUMENT_ID))
                .where(PAPERLESS_EXPORT_ITEM.EXPORT_ID.eq(exportId),
                        PAPERLESS_EXPORT_ITEM.STATUS.eq(ItemStatus.FAILED.name()))
                .orderBy(DOCUMENT.ID)
                .fetch(r -> new Failure(r.value1(), r.value2(), r.value3()));
    }

    /** The metadata of a document for the upload; empty if it was deleted meanwhile. */
    Optional<Metadata> metadata(long documentId) {
        Field<Long> effectiveProperty = DSL.coalesce(DOCUMENT.PROPERTY_ID,
                DSL.field(DSL.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(DOCUMENT.LEASE_ID))),
                DSL.field(DSL.select(TICKET.PROPERTY_ID).from(TICKET).where(TICKET.ID.eq(DOCUMENT.TICKET_ID))));
        Field<String> propertyName = DSL.field(DSL.select(PROPERTY.NAME).from(PROPERTY)
                .where(PROPERTY.ID.eq(effectiveProperty)));
        // The contact a document concerns: its own contact, or the vendor of the bill it belongs to.
        Field<Long> vendor = DSL.field(DSL.select(BILL.VENDOR_CONTACT_ID).from(BILL)
                .where(BILL.DOCUMENT_ID.eq(DOCUMENT.ID)).limit(1));
        Field<Long> contact = DSL.coalesce(DOCUMENT.CONTACT_ID, vendor);
        Field<String> contactName = DSL.field(DSL.select(CONTACT.DISPLAY_NAME).from(CONTACT)
                .where(CONTACT.ID.eq(contact)));
        Field<String> invoiceNumber = DSL.field(DSL.select(BILL.INVOICE_NUMBER).from(BILL)
                .where(BILL.DOCUMENT_ID.eq(DOCUMENT.ID)).limit(1));
        Field<BigDecimal> grossAmount = DSL.field(DSL.select(BILL.GROSS_AMOUNT).from(BILL)
                .where(BILL.DOCUMENT_ID.eq(DOCUMENT.ID)).limit(1));
        return dsl.select(DOCUMENT.DESCRIPTION, DOCUMENT.FILE_NAME, DOCUMENT.CATEGORY, DOCUMENT.CREATED_AT,
                        propertyName, contact, contactName, invoiceNumber, grossAmount)
                .from(DOCUMENT).where(DOCUMENT.ID.eq(documentId))
                .fetchOptional(r -> new Metadata(r.value1(), r.value2(), r.value3(), r.value4().toInstant(),
                        r.value5(), r.value6(), r.value7(), r.value8(), r.value9()));
    }

    /** The Paperless correspondent remembered for a contact (filed from the inbox before, requirement 164). */
    Optional<Long> correspondentOf(long contactId) {
        return dsl.select(PAPERLESS_ASSIGNMENT.PAPERLESS_ID).from(PAPERLESS_ASSIGNMENT)
                .where(PAPERLESS_ASSIGNMENT.KIND.eq("CORRESPONDENT"), PAPERLESS_ASSIGNMENT.CONTACT_ID.eq(contactId))
                .orderBy(PAPERLESS_ASSIGNMENT.UPDATED_AT.desc()).limit(1).fetchOptional(PAPERLESS_ASSIGNMENT.PAPERLESS_ID);
    }

    /** The Paperless document type remembered for a category (requirement 164). */
    Optional<Long> documentTypeOf(String category) {
        return dsl.select(PAPERLESS_ASSIGNMENT.PAPERLESS_ID).from(PAPERLESS_ASSIGNMENT)
                .where(PAPERLESS_ASSIGNMENT.KIND.eq("DOCUMENT_TYPE"), PAPERLESS_ASSIGNMENT.CATEGORY.eq(category))
                .orderBy(PAPERLESS_ASSIGNMENT.UPDATED_AT.desc()).limit(1).fetchOptional(PAPERLESS_ASSIGNMENT.PAPERLESS_ID);
    }
}
