package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.DOCUMENT_DISPATCH;
import static org.opentenancy.jooq.Tables.DOCUMENT_DISPATCH_DOCUMENT;
import static org.opentenancy.jooq.Tables.DOCUMENT_DISPATCH_RECIPIENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.jooq.tables.AppUser;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Dispatches of documents to the portals (requirement 092). Reads contacts, documents, leases and portal accounts
 * read-only for names and states, like the dashboard queries.
 */
@Repository
class DispatchRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final AppUser SENDER = APP_USER.as("sender");
    private static final AppUser WITHDRAWER = APP_USER.as("withdrawer");
    private static final SortOptions SORT = SortOptions.of(Map.of("sentAt", DOCUMENT_DISPATCH.SENT_AT,
            "subject", DOCUMENT_DISPATCH.SUBJECT), "sentAt", DOCUMENT_DISPATCH.ID);

    private static final Field<Integer> RECIPIENTS = DSL.field(DSL.selectCount().from(DOCUMENT_DISPATCH_RECIPIENT)
            .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))).as("recipients");
    private static final Field<Integer> READERS = DSL.field(DSL.selectCount().from(DOCUMENT_DISPATCH_RECIPIENT)
            .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID),
                    DOCUMENT_DISPATCH_RECIPIENT.READ_AT.isNotNull())).as("readers");
    private static final Field<Integer> DOCUMENTS = DSL.field(DSL.selectCount().from(DOCUMENT_DISPATCH_DOCUMENT)
            .where(DOCUMENT_DISPATCH_DOCUMENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))).as("documents");

    private final DSLContext dsl;

    DispatchRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A dispatch as the management lists it. */
    record Dispatch(long id, Long propertyId, String propertyName, String subject, String note, List<String> tags,
            int documentsSent, int documentsPresent, Instant sentAt, String sentByName, Instant withdrawnAt,
            String withdrawnByName, int recipients, int readers, int version) {

        boolean withdrawn() {
            return withdrawnAt != null;
        }

        @Override
        public String toString() {
            return "Dispatch[id=" + id + ", redacted]";
        }
    }

    /** A document of a dispatch; the file name can contain personal data. */
    record DispatchDocument(long documentId, String fileName, String mimeType, long sizeBytes, String category) {

        @Override
        public String toString() {
            return "DispatchDocument[id=" + documentId + ", redacted]";
        }
    }

    /** A recipient with the state of the notice and of the first opening. */
    record Recipient(long contactId, String name, Long leaseId, String leaseReference, boolean portalAccess,
            Instant notifiedAt, Instant readAt) {

        @Override
        public String toString() {
            return "Recipient[contact=" + contactId + ", redacted]";
        }
    }

    /** A contact offered as recipient. */
    record Candidate(long contactId, String name, boolean portalAccess, boolean email) {

        @Override
        public String toString() {
            return "Candidate[contact=" + contactId + ", redacted]";
        }
    }

    /** Filters of the dispatch list; null means all. */
    record Filter(Long propertyId, String tag, Boolean withdrawn, LocalDate from, LocalDate to, boolean unreadOnly) {
    }

    long insert(Long propertyId, String subject, String note, List<String> tags, int documentCount, Instant now,
            Long userId) {
        return dsl.insertInto(DOCUMENT_DISPATCH)
                .set(DOCUMENT_DISPATCH.PROPERTY_ID, propertyId)
                .set(DOCUMENT_DISPATCH.SUBJECT, subject)
                .set(DOCUMENT_DISPATCH.NOTE, note)
                .set(DOCUMENT_DISPATCH.TAGS, tags.toArray(String[]::new))
                .set(DOCUMENT_DISPATCH.DOCUMENT_COUNT, documentCount)
                .set(DOCUMENT_DISPATCH.SENT_AT, utc(now))
                .set(DOCUMENT_DISPATCH.SENT_BY, userId)
                .returning(DOCUMENT_DISPATCH.ID).fetchOne(DOCUMENT_DISPATCH.ID);
    }

    void insertDocuments(long dispatchId, List<Long> documentIds) {
        for (int i = 0; i < documentIds.size(); i++) {
            dsl.insertInto(DOCUMENT_DISPATCH_DOCUMENT)
                    .set(DOCUMENT_DISPATCH_DOCUMENT.DISPATCH_ID, dispatchId)
                    .set(DOCUMENT_DISPATCH_DOCUMENT.DOCUMENT_ID, documentIds.get(i))
                    .set(DOCUMENT_DISPATCH_DOCUMENT.POSITION, i)
                    .execute();
        }
    }

    void insertRecipient(long dispatchId, long contactId, Long leaseId) {
        dsl.insertInto(DOCUMENT_DISPATCH_RECIPIENT)
                .set(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID, dispatchId)
                .set(DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID, contactId)
                .set(DOCUMENT_DISPATCH_RECIPIENT.LEASE_ID, leaseId)
                .execute();
    }

    void markNotified(long dispatchId, Collection<Long> contactIds, Instant now) {
        if (contactIds.isEmpty()) {
            return;
        }
        dsl.update(DOCUMENT_DISPATCH_RECIPIENT).set(DOCUMENT_DISPATCH_RECIPIENT.NOTIFIED_AT, utc(now))
                .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(dispatchId),
                        DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID.in(contactIds))
                .execute();
    }

    /** Stores the first opening; later openings change nothing. */
    boolean markRead(long dispatchId, long contactId, Instant now) {
        return dsl.update(DOCUMENT_DISPATCH_RECIPIENT).set(DOCUMENT_DISPATCH_RECIPIENT.READ_AT, utc(now))
                .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(dispatchId),
                        DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID.eq(contactId),
                        DOCUMENT_DISPATCH_RECIPIENT.READ_AT.isNull())
                .execute() == 1;
    }

    boolean withdraw(long id, int version, Instant now, Long userId) {
        return dsl.update(DOCUMENT_DISPATCH)
                .set(DOCUMENT_DISPATCH.WITHDRAWN_AT, utc(now))
                .set(DOCUMENT_DISPATCH.WITHDRAWN_BY, userId)
                .where(DOCUMENT_DISPATCH.ID.eq(id), DOCUMENT_DISPATCH.VERSION.eq(version),
                        DOCUMENT_DISPATCH.WITHDRAWN_AT.isNull())
                .execute() == 1;
    }

    Optional<Dispatch> find(long id) {
        return select().where(DOCUMENT_DISPATCH.ID.eq(id)).fetchOptional(DispatchRepository::toDispatch);
    }

    PageResponse<Dispatch> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.propertyId() != null) {
            conditions.add(DOCUMENT_DISPATCH.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.tag() != null) {
            conditions.add(DSL.condition("{0} = any({1})", DSL.val(filter.tag()), DOCUMENT_DISPATCH.TAGS));
        }
        if (filter.withdrawn() != null) {
            conditions.add(filter.withdrawn() ? DOCUMENT_DISPATCH.WITHDRAWN_AT.isNotNull()
                    : DOCUMENT_DISPATCH.WITHDRAWN_AT.isNull());
        }
        if (filter.from() != null) {
            conditions.add(DOCUMENT_DISPATCH.SENT_AT.ge(filter.from().atStartOfDay(BERLIN).toOffsetDateTime()));
        }
        if (filter.to() != null) {
            conditions.add(DOCUMENT_DISPATCH.SENT_AT.lt(filter.to().plusDays(1).atStartOfDay(BERLIN)
                    .toOffsetDateTime()));
        }
        if (filter.unreadOnly()) {
            conditions.add(DSL.exists(DSL.selectOne().from(DOCUMENT_DISPATCH_RECIPIENT)
                    .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID),
                            DOCUMENT_DISPATCH_RECIPIENT.READ_AT.isNull())));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DOCUMENT_DISPATCH.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE));
        }
        Condition where = DSL.and(conditions);
        List<Dispatch> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort() == null ? "sentAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(DispatchRepository::toDispatch);
        long total = dsl.fetchCount(DSL.selectOne().from(DOCUMENT_DISPATCH).where(where));
        return PageResponse.of(items, query, total);
    }

    List<DispatchDocument> documents(long dispatchId) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.MIME_TYPE, DOCUMENT.SIZE_BYTES, DOCUMENT.CATEGORY)
                .from(DOCUMENT_DISPATCH_DOCUMENT)
                .join(DOCUMENT).on(DOCUMENT.ID.eq(DOCUMENT_DISPATCH_DOCUMENT.DOCUMENT_ID))
                .where(DOCUMENT_DISPATCH_DOCUMENT.DISPATCH_ID.eq(dispatchId))
                .orderBy(DOCUMENT_DISPATCH_DOCUMENT.POSITION)
                .fetch(r -> new DispatchDocument(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    List<Recipient> recipients(long dispatchId) {
        return dsl.select(DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID, CONTACT.DISPLAY_NAME,
                        DOCUMENT_DISPATCH_RECIPIENT.LEASE_ID, LEASE.REFERENCE, activeAccount(),
                        DOCUMENT_DISPATCH_RECIPIENT.NOTIFIED_AT, DOCUMENT_DISPATCH_RECIPIENT.READ_AT)
                .from(DOCUMENT_DISPATCH_RECIPIENT)
                .join(CONTACT).on(CONTACT.ID.eq(DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(DOCUMENT_DISPATCH_RECIPIENT.LEASE_ID))
                .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(dispatchId))
                .orderBy(DSL.lower(CONTACT.DISPLAY_NAME), CONTACT.ID)
                .fetch(r -> new Recipient(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        instant(r.value6()), instant(r.value7())));
    }

    /** The contacts with name, portal access and email, sorted by name; unknown IDs are left out. */
    List<Candidate> candidates(Set<Long> contactIds) {
        if (contactIds.isEmpty()) {
            return List.of();
        }
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME, activeAccount(),
                        CONTACT.EMAIL.isNotNull().and(CONTACT.EMAIL.ne("")).or(DSL.exists(DSL.selectOne()
                                .from(PORTAL_ACCOUNT).where(PORTAL_ACCOUNT.CONTACT_ID.eq(CONTACT.ID),
                                        PORTAL_ACCOUNT.LOGIN_EMAIL.isNotNull()))))
                .from(CONTACT)
                .where(CONTACT.ID.in(contactIds))
                .orderBy(DSL.lower(CONTACT.DISPLAY_NAME), CONTACT.ID)
                .fetch(r -> new Candidate(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** The documents that exist in the organization, not attachments of portal requests. */
    Set<Long> existingDocuments(Collection<Long> ids) {
        return dsl.select(DOCUMENT.ID).from(DOCUMENT)
                .where(DOCUMENT.ID.in(ids), DOCUMENT.PORTAL_REQUEST_ID.isNull())
                .fetchSet(DOCUMENT.ID);
    }

    boolean propertyExists(long propertyId) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(propertyId));
    }

    Optional<Long> propertyOfLease(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(Record1::value1);
    }

    // --- Portal side: only dispatches addressed to the contact and not withdrawn.

    /** A dispatch as the recipient sees it. */
    record PortalDispatch(long id, String subject, String note, List<String> tags, Instant sentAt, Instant readAt) {

        @Override
        public String toString() {
            return "PortalDispatch[id=" + id + ", redacted]";
        }
    }

    PageResponse<PortalDispatch> forContact(long contactId, PageQuery query) {
        Condition where = visibleTo(contactId);
        List<PortalDispatch> items = dsl.select(DOCUMENT_DISPATCH.ID, DOCUMENT_DISPATCH.SUBJECT,
                        DOCUMENT_DISPATCH.NOTE, DOCUMENT_DISPATCH.TAGS, DOCUMENT_DISPATCH.SENT_AT,
                        DOCUMENT_DISPATCH_RECIPIENT.READ_AT)
                .from(DOCUMENT_DISPATCH)
                .join(DOCUMENT_DISPATCH_RECIPIENT).on(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))
                .where(where)
                .orderBy(DOCUMENT_DISPATCH.SENT_AT.desc(), DOCUMENT_DISPATCH.ID.desc())
                .limit(query.size()).offset(query.offset())
                .fetch(r -> new PortalDispatch(r.value1(), r.value2(), r.value3(), tags(r.value4()),
                        instant(r.value5()), instant(r.value6())));
        long total = dsl.fetchCount(DSL.selectOne().from(DOCUMENT_DISPATCH)
                .join(DOCUMENT_DISPATCH_RECIPIENT).on(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))
                .where(where));
        return PageResponse.of(items, query, total);
    }

    int unreadOf(long contactId) {
        return dsl.fetchCount(DSL.selectOne().from(DOCUMENT_DISPATCH)
                .join(DOCUMENT_DISPATCH_RECIPIENT).on(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))
                .where(visibleTo(contactId), DOCUMENT_DISPATCH_RECIPIENT.READ_AT.isNull()));
    }

    boolean visible(long dispatchId, long contactId) {
        return dsl.fetchExists(DSL.selectOne().from(DOCUMENT_DISPATCH)
                .join(DOCUMENT_DISPATCH_RECIPIENT).on(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID))
                .where(visibleTo(contactId), DOCUMENT_DISPATCH.ID.eq(dispatchId)));
    }

    boolean contains(long dispatchId, long documentId) {
        return dsl.fetchExists(DOCUMENT_DISPATCH_DOCUMENT, DOCUMENT_DISPATCH_DOCUMENT.DISPATCH_ID.eq(dispatchId),
                DOCUMENT_DISPATCH_DOCUMENT.DOCUMENT_ID.eq(documentId));
    }

    private static Condition visibleTo(long contactId) {
        return DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID.eq(contactId).and(DOCUMENT_DISPATCH.WITHDRAWN_AT.isNull());
    }

    private static Field<Boolean> activeAccount() {
        return DSL.field(DSL.exists(DSL.selectOne().from(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.CONTACT_ID.eq(CONTACT.ID),
                        PORTAL_ACCOUNT.STATUS.eq(PortalAccountRepository.Status.ACTIVE.name()))));
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(DOCUMENT_DISPATCH.fields())
                .select(PROPERTY.NAME, SENDER.DISPLAY_NAME, WITHDRAWER.DISPLAY_NAME, RECIPIENTS, READERS, DOCUMENTS)
                .from(DOCUMENT_DISPATCH)
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(DOCUMENT_DISPATCH.PROPERTY_ID))
                .leftJoin(SENDER).on(SENDER.ID.eq(DOCUMENT_DISPATCH.SENT_BY))
                .leftJoin(WITHDRAWER).on(WITHDRAWER.ID.eq(DOCUMENT_DISPATCH.WITHDRAWN_BY));
    }

    private static Dispatch toDispatch(Record r) {
        return new Dispatch(r.get(DOCUMENT_DISPATCH.ID), r.get(DOCUMENT_DISPATCH.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(DOCUMENT_DISPATCH.SUBJECT), r.get(DOCUMENT_DISPATCH.NOTE), tags(r.get(DOCUMENT_DISPATCH.TAGS)),
                r.get(DOCUMENT_DISPATCH.DOCUMENT_COUNT), r.get(DOCUMENTS), instant(r.get(DOCUMENT_DISPATCH.SENT_AT)),
                r.get(SENDER.DISPLAY_NAME), instant(r.get(DOCUMENT_DISPATCH.WITHDRAWN_AT)),
                r.get(WITHDRAWER.DISPLAY_NAME), r.get(RECIPIENTS), r.get(READERS), r.get(DOCUMENT_DISPATCH.VERSION));
    }

    private static List<String> tags(String[] tags) {
        return tags == null ? List.of() : Arrays.asList(tags);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
