package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.DOCUMENT_TEXT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.TICKET_DOCUMENT;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.Bill;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. Reads names and the
 * archive flag of properties, units and contacts from the tables of the other modules; the composite foreign keys
 * keep everything in one organization.
 */
@Repository
class DocumentRepository {

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "fileName", DSL.lower(DOCUMENT.FILE_NAME),
            "category", DOCUMENT.CATEGORY,
            "sizeBytes", DOCUMENT.SIZE_BYTES,
            "createdAt", DOCUMENT.CREATED_AT), "createdAt", DOCUMENT.ID);

    private static final char LIKE_ESCAPE = '\\';

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Berlin");

    /** The bills a document belongs to (requirement 170), aliased so a list can join it next to other tables. */
    private static final Bill DOCUMENT_BILL = BILL.as("document_bill");

    /**
     * The newest recorded bill whose document or e-invoice original is the document (decision 627): a voided bill
     * does not count, several recorded bills (possible through the API) give the newest by invoice date, then id.
     */
    private static final Field<Long> DOCUMENT_BILL_ID = DSL.field(DSL.select(BILL.ID).from(BILL)
            .where(BILL.STATUS.eq("RECORDED"),
                    BILL.DOCUMENT_ID.eq(DOCUMENT.ID).or(BILL.E_INVOICE_DOCUMENT_ID.eq(DOCUMENT.ID)))
            .orderBy(BILL.INVOICE_DATE.desc(), BILL.ID.desc())
            .limit(1));

    /** Neither of a contact nor marked as personal (see {@link Document#restricted()}). */
    private static final Condition UNRESTRICTED = DOCUMENT.CONTACT_ID.isNull().and(DOCUMENT.PERSONAL.isFalse());

    private final DSLContext dsl;

    DocumentRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Documents of the property and, if requested, of its units. */
    PageResponse<Document> findByProperty(long propertyId, boolean includeUnits, Long unitId,
            DocumentCategory category, boolean includeContacts, PageQuery query) {
        Condition scope = DOCUMENT.PROPERTY_ID.eq(propertyId);
        if (unitId != null) {
            scope = scope.and(DOCUMENT.UNIT_ID.eq(unitId));
        } else if (!includeUnits) {
            scope = scope.and(DOCUMENT.UNIT_ID.isNull());
        }
        return page(visible(scope, includeContacts), category, query);
    }

    PageResponse<Document> findByContact(long contactId, DocumentCategory category, PageQuery query) {
        return page(DOCUMENT.CONTACT_ID.eq(contactId), category, query);
    }

    PageResponse<Document> findByLease(long leaseId, DocumentCategory category, boolean includeContacts,
            PageQuery query) {
        return page(visible(DOCUMENT.LEASE_ID.eq(leaseId), includeContacts), category, query);
    }

    /** The documents of the ticket and those linked to it from elsewhere (requirement 170). */
    PageResponse<Document> findByTicket(long ticketId, DocumentCategory category, boolean includeContacts,
            PageQuery query) {
        return page(visible(DOCUMENT.TICKET_ID.eq(ticketId).or(DSL.exists(DSL.selectOne().from(TICKET_DOCUMENT)
                .where(TICKET_DOCUMENT.DOCUMENT_ID.eq(DOCUMENT.ID), TICKET_DOCUMENT.TICKET_ID.eq(ticketId)))),
                includeContacts), category, query);
    }

    private static Condition visible(Condition scope, boolean includeContacts) {
        return includeContacts ? scope : scope.and(UNRESTRICTED);
    }

    /**
     * All documents of the organization for the document list: search in file name and description, optionally one
     * category and one property (documents of the property, its units, its leases and its tickets). Contact
     * documents only with {@code includeContacts} (sensitive personal data, decision 10).
     */
    PageResponse<DocumentListEntry> findAll(DocumentCategory category, Long propertyId, boolean includeContacts,
            PageQuery query) {
        return findAll(category, propertyId, includeContacts, null, null, query);
    }

    /** As above, uploaded between {@code from} and {@code to} (days in Europe/Berlin, both optional). */
    PageResponse<DocumentListEntry> findAll(DocumentCategory category, Long propertyId, boolean includeContacts,
            LocalDate from, LocalDate to, PageQuery query) {
        Field<Long> effectiveProperty = DSL.coalesce(DOCUMENT.PROPERTY_ID, LEASE.PROPERTY_ID, TICKET.PROPERTY_ID);
        List<Condition> conditions = new ArrayList<>();
        // Attachments of portal requests are shown with their request (requirement 059).
        conditions.add(DOCUMENT.PORTAL_REQUEST_ID.isNull());
        if (category != null) {
            conditions.add(DOCUMENT.CATEGORY.eq(category.name()));
        }
        if (propertyId != null) {
            conditions.add(effectiveProperty.eq(propertyId));
        }
        if (!includeContacts) {
            conditions.add(UNRESTRICTED);
        }
        if (from != null) {
            conditions.add(DOCUMENT.CREATED_AT.ge(from.atStartOfDay(BUSINESS_ZONE).toOffsetDateTime()));
        }
        if (to != null) {
            conditions.add(DOCUMENT.CREATED_AT.lt(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toOffsetDateTime()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            // Also by the text of the document (requirement 167).
            conditions.add(DOCUMENT.FILE_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE)
                    .or(DOCUMENT.DESCRIPTION.likeIgnoreCase(pattern, LIKE_ESCAPE))
                    .or(DocumentFullText.matches(DOCUMENT.ID, query.q())));
        }
        List<DocumentListEntry> items = dsl.select(DOCUMENT.fields())
                .select(UNIT.NAME, effectiveProperty.as("effective_property_id"), PROPERTY.NAME, LEASE.REFERENCE,
                        TICKET.TITLE, CONTACT.DISPLAY_NAME, DOCUMENT_TEXT.STATUS, DOCUMENT_BILL.ID,
                        DOCUMENT_BILL.INVOICE_NUMBER, DOCUMENT_BILL.INVOICE_DATE)
                .from(DOCUMENT)
                .leftJoin(UNIT).on(UNIT.ID.eq(DOCUMENT.UNIT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(DOCUMENT.LEASE_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(DOCUMENT.TICKET_ID))
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(effectiveProperty))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(DOCUMENT.CONTACT_ID))
                .leftJoin(DOCUMENT_TEXT).on(DOCUMENT_TEXT.DOCUMENT_ID.eq(DOCUMENT.ID))
                .leftJoin(DOCUMENT_BILL).on(DOCUMENT_BILL.ID.eq(DOCUMENT_BILL_ID))
                .where(conditions)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(r -> new DocumentListEntry(toDocument(r), r.get("effective_property_id", Long.class),
                        r.get(PROPERTY.NAME), r.get(LEASE.REFERENCE), r.get(TICKET.TITLE),
                        r.get(CONTACT.DISPLAY_NAME)));
        int total = dsl.fetchCount(dsl.select(DOCUMENT.ID)
                .from(DOCUMENT)
                .leftJoin(LEASE).on(LEASE.ID.eq(DOCUMENT.LEASE_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(DOCUMENT.TICKET_ID))
                .where(conditions));
        return PageResponse.of(items, query, total);
    }

    Optional<Document> find(long id) {
        return select().where(DOCUMENT.ID.eq(id)).fetchOptional(DocumentRepository::toDocument);
    }

    long insert(DocumentTarget target, String fileName, FileType type, long sizeBytes, String sha256,
            String storageKey, DocumentMetadata metadata, PortalAudience audience, Instant sharedAt) {
        return dsl.insertInto(DOCUMENT)
                .set(DOCUMENT.PROPERTY_ID, target.propertyId())
                .set(DOCUMENT.UNIT_ID, target.unitId())
                .set(DOCUMENT.CONTACT_ID, target.contactId())
                .set(DOCUMENT.LEASE_ID, target.leaseId())
                .set(DOCUMENT.TICKET_ID, target.ticketId())
                .set(DOCUMENT.PORTAL_REQUEST_ID, target.portalRequestId())
                .set(DOCUMENT.FILE_NAME, fileName)
                .set(DOCUMENT.MIME_TYPE, type.mimeType())
                .set(DOCUMENT.SIZE_BYTES, sizeBytes)
                .set(DOCUMENT.SHA256, sha256)
                .set(DOCUMENT.STORAGE_KEY, storageKey)
                .set(DOCUMENT.CATEGORY, metadata.category().name())
                .set(DOCUMENT.DESCRIPTION, metadata.description())
                .set(DOCUMENT.RETENTION_UNTIL, metadata.retentionUntil())
                .set(DOCUMENT.VALID_UNTIL, metadata.validUntil())
                .set(DOCUMENT.PICTURE_TYPE, metadata.pictureType())
                .set(DOCUMENT.CAPTION, metadata.caption())
                .set(DOCUMENT.PORTAL_AUDIENCE, audience.name())
                .set(DOCUMENT.SHARED_AT, sharedAt == null ? null : sharedAt.atOffset(ZoneOffset.UTC))
                .returning(DOCUMENT.ID)
                .fetchSingle(DOCUMENT.ID);
    }

    /** Marks the document as e-invoice (requirement 182). */
    void markEInvoice(long id) {
        dsl.update(DOCUMENT).set(DOCUMENT.E_INVOICE, true).where(DOCUMENT.ID.eq(id)).execute();
    }

    void linkToNote(long id, long noteId) {
        dsl.update(DOCUMENT).set(DOCUMENT.CONTACT_NOTE_ID, noteId).set(DOCUMENT.PERSONAL, true)
                .where(DOCUMENT.ID.eq(id)).execute();
    }

    /** Only for users who may see personal data from now on. */
    void restrict(long id) {
        dsl.update(DOCUMENT).set(DOCUMENT.PERSONAL, true).where(DOCUMENT.ID.eq(id)).execute();
    }

    List<Document> ofNote(long noteId) {
        return dsl.select(DOCUMENT.ID).from(DOCUMENT).where(DOCUMENT.CONTACT_NOTE_ID.eq(noteId))
                .orderBy(DOCUMENT.ID).fetch(DOCUMENT.ID).stream().map(id -> find(id).orElseThrow()).toList();
    }

    void deleteById(long id) {
        dsl.deleteFrom(DOCUMENT).where(DOCUMENT.ID.eq(id)).execute();
    }

    /** False if the document does not exist or has a different version. */
    boolean update(long id, int expectedVersion, DocumentMetadata metadata) {
        return dsl.update(DOCUMENT)
                .set(DOCUMENT.CATEGORY, metadata.category().name())
                .set(DOCUMENT.DESCRIPTION, metadata.description())
                .set(DOCUMENT.RETENTION_UNTIL, metadata.retentionUntil())
                .set(DOCUMENT.VALID_UNTIL, metadata.validUntil())
                .set(DOCUMENT.PICTURE_TYPE, metadata.pictureType())
                .set(DOCUMENT.CAPTION, metadata.caption())
                .where(DOCUMENT.ID.eq(id), DOCUMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Shares the document with an audience of the portal or withdraws it; false on a version conflict. */
    boolean setPortalAudience(long id, int expectedVersion, PortalAudience audience, Instant now) {
        return dsl.update(DOCUMENT)
                .set(DOCUMENT.PORTAL_AUDIENCE, audience.name())
                .set(DOCUMENT.SHARED_AT, audience != PortalAudience.NONE ? now.atOffset(ZoneOffset.UTC) : null)
                .where(DOCUMENT.ID.eq(id), DOCUMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /**
     * Documents shared with the portal that belong to one of the leases, the contact, one of the tickets or (whole
     * property or one of the units) one of the properties; newest first.
     */
    PageResponse<Document> findShared(PortalDocumentScope scope, PageQuery query) {
        Condition condition = scope.condition();
        if (query.q() != null) {
            // Title and file name without case and accents (requirement 141, portal search).
            String text = query.q().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_");
            condition = condition.and(DSL.function("ot_unaccent", String.class, DSL.coalesce(DOCUMENT.DESCRIPTION, "")
                    .concat(" ").concat(DOCUMENT.FILE_NAME)).like(DSL.val("%")
                    .concat(DSL.function("ot_unaccent", String.class, DSL.val(text))).concat("%"))
                    // The text of the document as well (requirement 167, decision 443).
                    .or(DocumentFullText.matches(DOCUMENT.ID, query.q())));
        }
        List<Document> items = select().where(condition)
                .orderBy(DOCUMENT.SHARED_AT.desc().nullsLast(), DOCUMENT.ID.desc())
                .limit(query.size())
                .offset(query.offset())
                .fetch(DocumentRepository::toDocument);
        return PageResponse.of(items, query, dsl.fetchCount(DOCUMENT, condition));
    }

    List<Document> findSharedOfTicket(long ticketId) {
        return select().where(DOCUMENT.TICKET_ID.eq(ticketId), DOCUMENT.PORTAL_AUDIENCE.ne(PortalAudience.NONE.name()))
                .orderBy(DOCUMENT.CREATED_AT, DOCUMENT.ID)
                .fetch(DocumentRepository::toDocument);
    }

    /** Number of documents of the ticket in the category shared with the portal. */
    int countShared(long ticketId, DocumentCategory category) {
        return dsl.fetchCount(DOCUMENT, DOCUMENT.TICKET_ID.eq(ticketId), DOCUMENT.CATEGORY.eq(category.name()),
                DOCUMENT.PORTAL_AUDIENCE.ne(PortalAudience.NONE.name()));
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(DOCUMENT).where(DOCUMENT.ID.eq(id), DOCUMENT.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** Empty if the property does not exist (in this organization); otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    /** Empty if the lease does not exist; otherwise its property (leases of archived properties are read-only). */
    Optional<Long> leaseProperty(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(Record1::value1);
    }

    /** Empty if the ticket does not exist; otherwise its property (tickets of archived properties are read-only). */
    Optional<Long> ticketProperty(long ticketId) {
        return dsl.select(TICKET.PROPERTY_ID).from(TICKET).where(TICKET.ID.eq(ticketId))
                .fetchOptional(Record1::value1);
    }

    void requireRequest(long requestId) {
        if (!dsl.fetchExists(PORTAL_REQUEST, PORTAL_REQUEST.ID.eq(requestId))) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND);
        }
    }

    /** Documents of a portal request, oldest first (requirement 059). */
    List<Document> ofRequest(long requestId) {
        return select().where(DOCUMENT.PORTAL_REQUEST_ID.eq(requestId)).orderBy(DOCUMENT.ID)
                .fetch(DocumentRepository::toDocument);
    }

    /** Moves an attachment of a request to a property or unit, e.g. the photo of an approved reading. */
    boolean moveRequestDocument(long requestId, long documentId, long propertyId, Long unitId, String pictureType) {
        return dsl.update(DOCUMENT)
                .set(DOCUMENT.PORTAL_REQUEST_ID, (Long) null)
                .set(DOCUMENT.PROPERTY_ID, propertyId)
                .set(DOCUMENT.UNIT_ID, unitId)
                .set(DOCUMENT.PICTURE_TYPE, DSL.when(DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()),
                        DSL.inline(pictureType)).otherwise(DSL.inline((String) null)))
                .where(DOCUMENT.ID.eq(documentId), DOCUMENT.PORTAL_REQUEST_ID.eq(requestId))
                .execute() == 1;
    }

    /** Moves an attachment of a request to a contact as proof (requirement 061). */
    boolean moveRequestDocumentToContact(long requestId, long documentId, long contactId) {
        return dsl.update(DOCUMENT)
                .set(DOCUMENT.PORTAL_REQUEST_ID, (Long) null)
                .set(DOCUMENT.CONTACT_ID, contactId)
                .set(DOCUMENT.CATEGORY, DocumentCategory.PROOF.name())
                .set(DOCUMENT.PICTURE_TYPE, (String) null)
                .where(DOCUMENT.ID.eq(documentId), DOCUMENT.PORTAL_REQUEST_ID.eq(requestId))
                .execute() == 1;
    }

    int countOfRequest(long requestId) {
        return dsl.fetchCount(DOCUMENT, DOCUMENT.PORTAL_REQUEST_ID.eq(requestId));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    boolean existsFor(Condition condition) {
        return dsl.fetchExists(DOCUMENT, condition);
    }

    private PageResponse<Document> page(Condition scope, DocumentCategory category, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(scope);
        if (category != null) {
            conditions.add(DOCUMENT.CATEGORY.eq(category.name()));
        }
        List<Document> items = select().where(conditions)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(DocumentRepository::toDocument);
        return PageResponse.of(items, query, dsl.fetchCount(DOCUMENT, conditions));
    }

    /** The passages of the documents' texts around the search text (requirement 167). */
    Map<Long, String> passages(Collection<Long> ids, String text) {
        return DocumentFullText.passages(dsl, ids, text);
    }

    /** What a ticket made from a document starts with (requirement 170); values may be empty. */
    record TicketProposal(String title, Long propertyId, Long unitId, Long reporterContactId, String reporterName,
            String description, List<String> linkedTickets) {

        @Override
        public String toString() {
            return "TicketProposal[propertyId=" + propertyId + ", redacted]";
        }
    }

    /**
     * The ticket proposal of a document: title from description or file name, property and unit of the document (or
     * of its lease or ticket), the reporter (the document's contact or the first tenant of its lease) and the start
     * of the recognized text (requirement 167).
     */
    Optional<TicketProposal> ticketProposal(long documentId) {
        Field<Long> property = DSL.coalesce(DOCUMENT.PROPERTY_ID,
                DSL.field(DSL.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(DOCUMENT.LEASE_ID))),
                DSL.field(DSL.select(TICKET.PROPERTY_ID).from(TICKET).where(TICKET.ID.eq(DOCUMENT.TICKET_ID))));
        Field<Long> tenant = DSL.field(DSL.select(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                .where(LEASE_PARTY.LEASE_ID.eq(DOCUMENT.LEASE_ID), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(LEASE_PARTY.ID).limit(1));
        Field<Long> reporter = DSL.coalesce(DOCUMENT.CONTACT_ID, tenant);
        Field<String> reporterName = DSL.field(DSL.select(CONTACT.DISPLAY_NAME).from(CONTACT)
                .where(CONTACT.ID.eq(reporter)));
        Field<String> text = DSL.field(DSL.select(DSL.left(DOCUMENT_TEXT.CONTENT, 500)).from(DOCUMENT_TEXT)
                .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(DOCUMENT.ID)));
        return dsl.select(DOCUMENT.DESCRIPTION, DOCUMENT.FILE_NAME, property, DOCUMENT.UNIT_ID, reporter,
                        reporterName, text, DOCUMENT.TICKET_ID)
                .from(DOCUMENT).where(DOCUMENT.ID.eq(documentId))
                .fetchOptional(r -> {
                    List<String> linked = new ArrayList<>(dsl.select(TICKET.NUMBER).from(TICKET)
                            .where(TICKET.ID.eq(r.value8()).or(TICKET.ID.in(DSL.select(TICKET_DOCUMENT.TICKET_ID)
                                    .from(TICKET_DOCUMENT).where(TICKET_DOCUMENT.DOCUMENT_ID.eq(documentId)))))
                            .orderBy(TICKET.NUMBER)
                            .fetch(n -> "T-%06d".formatted(n.value1())));
                    String title = r.value1() != null && !r.value1().isBlank() ? r.value1().strip()
                            : withoutExtension(r.value2());
                    return new TicketProposal(title.length() > 200 ? title.substring(0, 200) : title, r.value3(),
                            r.value4(), r.value5(), r.value6(), r.value7(), linked);
                });
    }

    private static String withoutExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    /** Records the Paperless-ngx document a stored document was filed from (requirement 164). */
    void paperlessSource(long id, long paperlessDocumentId) {
        dsl.update(DOCUMENT).set(DOCUMENT.PAPERLESS_DOCUMENT_ID, paperlessDocumentId).where(DOCUMENT.ID.eq(id))
                .execute();
    }

    /** A stored document with the same content, the oldest first (requirement 164: the same scan twice). */
    Optional<Long> withSha256(String sha256) {
        return dsl.select(DOCUMENT.ID).from(DOCUMENT).where(DOCUMENT.SHA256.eq(sha256)).orderBy(DOCUMENT.ID).limit(1)
                .fetchOptional(DOCUMENT.ID);
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(DOCUMENT.fields())
                .select(UNIT.NAME, DOCUMENT_TEXT.STATUS, DOCUMENT_BILL.ID, DOCUMENT_BILL.INVOICE_NUMBER,
                        DOCUMENT_BILL.INVOICE_DATE)
                .from(DOCUMENT)
                .leftJoin(UNIT).on(UNIT.ID.eq(DOCUMENT.UNIT_ID))
                .leftJoin(DOCUMENT_TEXT).on(DOCUMENT_TEXT.DOCUMENT_ID.eq(DOCUMENT.ID))
                .leftJoin(DOCUMENT_BILL).on(DOCUMENT_BILL.ID.eq(DOCUMENT_BILL_ID));
    }

    private static Document toDocument(Record r) {
        DocumentTarget target = new DocumentTarget(r.get(DOCUMENT.PROPERTY_ID), r.get(DOCUMENT.UNIT_ID),
                r.get(DOCUMENT.CONTACT_ID), r.get(DOCUMENT.LEASE_ID), r.get(DOCUMENT.TICKET_ID),
                r.get(DOCUMENT.PORTAL_REQUEST_ID));
        return new Document(r.get(DOCUMENT.ID), target, r.get(UNIT.NAME), r.get(DOCUMENT.FILE_NAME),
                r.get(DOCUMENT.MIME_TYPE), r.get(DOCUMENT.SIZE_BYTES), r.get(DOCUMENT.SHA256),
                r.get(DOCUMENT.STORAGE_KEY), DocumentCategory.valueOf(r.get(DOCUMENT.CATEGORY)),
                r.get(DOCUMENT.DESCRIPTION), r.get(DOCUMENT.RETENTION_UNTIL), r.get(DOCUMENT.VALID_UNTIL),
                r.get(DOCUMENT.PICTURE_TYPE), r.get(DOCUMENT.CAPTION),
                PortalAudience.valueOf(r.get(DOCUMENT.PORTAL_AUDIENCE)),
                r.get(DOCUMENT.SHARED_AT) == null ? null : r.get(DOCUMENT.SHARED_AT).toInstant(),
                r.get(DOCUMENT.CREATED_AT).toInstant(), r.get(DOCUMENT.PAPERLESS_DOCUMENT_ID),
                textStatus(r), Boolean.TRUE.equals(r.get(DOCUMENT.E_INVOICE)), bill(r),
                Boolean.TRUE.equals(r.get(DOCUMENT.PERSONAL)), r.get(DOCUMENT.VERSION));
    }

    private static DocumentBill bill(Record r) {
        int index = r.indexOf(DOCUMENT_BILL.ID);
        Long id = index < 0 ? null : r.get(index, Long.class);
        return id == null ? null
                : new DocumentBill(id, r.get(DOCUMENT_BILL.INVOICE_NUMBER), r.get(DOCUMENT_BILL.INVOICE_DATE));
    }

    private static DocumentTextStatus textStatus(Record r) {
        int index = r.indexOf(DOCUMENT_TEXT.STATUS);
        String status = index < 0 ? null : r.get(index, String.class);
        return status == null ? null : DocumentTextStatus.valueOf(status);
    }
}
