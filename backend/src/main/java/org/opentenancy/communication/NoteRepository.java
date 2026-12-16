package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_NOTE;
import static org.opentenancy.jooq.Tables.CONTACT_NOTE_LINK;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.DOCUMENT_DISPATCH;
import static org.opentenancy.jooq.Tables.DOCUMENT_DISPATCH_RECIPIENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.time.TimeConfig;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Record8;
import org.jooq.SelectConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Notes of calls, emails and conversations and the communication timeline of an object (requirement 093). The
 * timeline reads letters, outgoing emails and dispatches read-only, like the dashboard queries.
 */
@Repository
class NoteRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final int SUMMARY_LENGTH = 300;

    private final DSLContext dsl;

    NoteRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum NoteKind {
        CALL,
        EMAIL,
        MEETING,
        OTHER
    }

    enum Direction {
        IN,
        OUT
    }

    /** The object a note concerns: exactly one of the IDs is set. */
    record Link(Long propertyId, Long unitId, Long contactId, Long leaseId) {

        Link {
            int set = (propertyId == null ? 0 : 1) + (unitId == null ? 0 : 1) + (contactId == null ? 0 : 1)
                    + (leaseId == null ? 0 : 1);
            if (set != 1) {
                throw new IllegalArgumentException("A link names exactly one object");
            }
        }
    }

    /** A link with the name of its object, e.g. "Schulz, Jonas" or "WE 01 (Wohnanlage Lindenhof)". */
    record NamedLink(Link link, String label) {

        @Override
        public String toString() {
            return "NamedLink[" + link + ", redacted]";
        }
    }

    record NoteData(NoteKind kind, Direction direction, Instant occurredAt, String subject, String body,
            String emailFrom, String emailTo, Long taskId) {

        @Override
        public String toString() {
            return "NoteData[kind=" + kind + ", redacted]";
        }
    }

    record Note(long id, NoteData data, List<NamedLink> links, String authorName, Instant createdAt, int version) {

        @Override
        public String toString() {
            return "Note[id=" + id + ", redacted]";
        }
    }

    long insert(NoteData data) {
        return dsl.insertInto(CONTACT_NOTE)
                .set(CONTACT_NOTE.KIND, data.kind().name())
                .set(CONTACT_NOTE.DIRECTION, data.direction() == null ? null : data.direction().name())
                .set(CONTACT_NOTE.OCCURRED_AT, utc(data.occurredAt()))
                .set(CONTACT_NOTE.SUBJECT, data.subject())
                .set(CONTACT_NOTE.BODY, data.body())
                .set(CONTACT_NOTE.EMAIL_FROM, data.emailFrom())
                .set(CONTACT_NOTE.EMAIL_TO, data.emailTo())
                .set(CONTACT_NOTE.TASK_ID, data.taskId())
                .returning(CONTACT_NOTE.ID).fetchSingle(CONTACT_NOTE.ID);
    }

    boolean update(long id, int version, NoteData data) {
        return dsl.update(CONTACT_NOTE)
                .set(CONTACT_NOTE.KIND, data.kind().name())
                .set(CONTACT_NOTE.DIRECTION, data.direction() == null ? null : data.direction().name())
                .set(CONTACT_NOTE.OCCURRED_AT, utc(data.occurredAt()))
                .set(CONTACT_NOTE.SUBJECT, data.subject())
                .set(CONTACT_NOTE.BODY, data.body())
                .set(CONTACT_NOTE.EMAIL_FROM, data.emailFrom())
                .set(CONTACT_NOTE.EMAIL_TO, data.emailTo())
                .set(CONTACT_NOTE.TASK_ID, data.taskId())
                .where(CONTACT_NOTE.ID.eq(id), CONTACT_NOTE.VERSION.eq(version))
                .execute() == 1;
    }

    /**
     * Replaces the links; links that stay are kept as rows. New links are added first: removing the last old link
     * first would delete the note (trigger of changeset 0104).
     */
    void replaceLinks(long noteId, List<Link> links) {
        List<Link> current = links(noteId).stream().map(NamedLink::link).toList();
        for (Link link : links) {
            if (!current.contains(link)) {
                dsl.insertInto(CONTACT_NOTE_LINK)
                        .set(CONTACT_NOTE_LINK.NOTE_ID, noteId)
                        .set(CONTACT_NOTE_LINK.PROPERTY_ID, link.propertyId())
                        .set(CONTACT_NOTE_LINK.UNIT_ID, link.unitId())
                        .set(CONTACT_NOTE_LINK.CONTACT_ID, link.contactId())
                        .set(CONTACT_NOTE_LINK.LEASE_ID, link.leaseId())
                        .execute();
            }
        }
        for (Link link : current) {
            if (!links.contains(link)) {
                dsl.deleteFrom(CONTACT_NOTE_LINK).where(CONTACT_NOTE_LINK.NOTE_ID.eq(noteId), matches(link))
                        .execute();
            }
        }
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(CONTACT_NOTE).where(CONTACT_NOTE.ID.eq(id), CONTACT_NOTE.VERSION.eq(version))
                .execute() == 1;
    }

    void delete(long id) {
        dsl.deleteFrom(CONTACT_NOTE).where(CONTACT_NOTE.ID.eq(id)).execute();
    }

    Optional<Note> find(long id) {
        return dsl.select(CONTACT_NOTE.fields()).select(APP_USER.DISPLAY_NAME)
                .from(CONTACT_NOTE)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(CONTACT_NOTE.CREATED_BY))
                .where(CONTACT_NOTE.ID.eq(id))
                .fetchOptional(r -> new Note(r.get(CONTACT_NOTE.ID), data(r), links(r.get(CONTACT_NOTE.ID)),
                        r.get(APP_USER.DISPLAY_NAME), r.get(CONTACT_NOTE.CREATED_AT).toInstant(),
                        r.get(CONTACT_NOTE.VERSION)));
    }

    List<NamedLink> links(long noteId) {
        Field<String> unitLabel = DSL.concat(UNIT.NAME, DSL.inline(" ("), PROPERTY.NAME, DSL.inline(")"));
        Field<String> label = DSL.coalesce(CONTACT.DISPLAY_NAME, LEASE.REFERENCE, DSL.when(UNIT.ID.isNotNull(),
                unitLabel), PROPERTY.NAME);
        return dsl.select(CONTACT_NOTE_LINK.PROPERTY_ID, CONTACT_NOTE_LINK.UNIT_ID, CONTACT_NOTE_LINK.CONTACT_ID,
                        CONTACT_NOTE_LINK.LEASE_ID, label)
                .from(CONTACT_NOTE_LINK)
                .leftJoin(CONTACT).on(CONTACT.ID.eq(CONTACT_NOTE_LINK.CONTACT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(CONTACT_NOTE_LINK.LEASE_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(CONTACT_NOTE_LINK.UNIT_ID))
                .leftJoin(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(DSL.coalesce(CONTACT_NOTE_LINK.PROPERTY_ID, BUILDING.PROPERTY_ID)))
                .where(CONTACT_NOTE_LINK.NOTE_ID.eq(noteId))
                .orderBy(CONTACT_NOTE_LINK.ID)
                .fetch(r -> new NamedLink(new Link(r.value1(), r.value2(), r.value3(), r.value4()),
                        r.value5() == null ? "#" : r.value5()));
    }

    /** Whether the object exists in the organization (row-level security). */
    boolean exists(Link link) {
        if (link.propertyId() != null) {
            return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(link.propertyId()));
        }
        if (link.unitId() != null) {
            return dsl.fetchExists(UNIT, UNIT.ID.eq(link.unitId()));
        }
        if (link.contactId() != null) {
            return dsl.fetchExists(CONTACT, CONTACT.ID.eq(link.contactId()));
        }
        return dsl.fetchExists(LEASE, LEASE.ID.eq(link.leaseId()));
    }

    boolean taskExists(long taskId) {
        return dsl.fetchExists(org.opentenancy.jooq.Tables.TASK, org.opentenancy.jooq.Tables.TASK.ID.eq(taskId));
    }

    /** Stores the Message-ID of the email kept with the note (requirement 159). */
    void setMessageId(long id, String messageId) {
        dsl.update(CONTACT_NOTE).set(CONTACT_NOTE.MESSAGE_ID, messageId).where(CONTACT_NOTE.ID.eq(id)).execute();
    }

    /** The note that already keeps the email with this Message-ID, the oldest first. */
    Optional<Long> withMessageId(String messageId) {
        return dsl.select(CONTACT_NOTE.ID).from(CONTACT_NOTE).where(CONTACT_NOTE.MESSAGE_ID.eq(messageId))
                .orderBy(CONTACT_NOTE.ID).limit(1).fetchOptional(CONTACT_NOTE.ID);
    }

    /** An email of the correspondence (requirement 159): a note of kind EMAIL. */
    record EmailEntry(long id, Instant occurredAt, Direction direction, String subject, String emailFrom,
            String emailTo, List<NamedLink> links, int files) {

        @Override
        public String toString() {
            return "EmailEntry[id=" + id + ", redacted]";
        }
    }

    /** The emails of the correspondence, newest first; searched in subject, sender and recipients. */
    PageResponse<EmailEntry> emails(Direction direction, Long propertyId, Long contactId, LocalDate from,
            LocalDate to, PageQuery query) {
        String pattern = query.containsPattern();
        Condition where = CONTACT_NOTE.KIND.eq(NoteKind.EMAIL.name())
                .and(direction == null ? DSL.noCondition() : CONTACT_NOTE.DIRECTION.eq(direction.name()))
                .and(pattern == null ? DSL.noCondition()
                        : CONTACT_NOTE.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE)
                                .or(CONTACT_NOTE.EMAIL_FROM.likeIgnoreCase(pattern, LIKE_ESCAPE))
                                .or(CONTACT_NOTE.EMAIL_TO.likeIgnoreCase(pattern, LIKE_ESCAPE)))
                .and(propertyId == null ? DSL.noCondition() : noteScope(new Scope(propertyId, null, null, null,
                        false)))
                // The contact itself, or a lease in which it is a tenant (requirement 218, decision 619).
                .and(contactId == null ? DSL.noCondition() : CONTACT_NOTE.ID.in(DSL.select(CONTACT_NOTE_LINK.NOTE_ID)
                        .from(CONTACT_NOTE_LINK).where(CONTACT_NOTE_LINK.CONTACT_ID.eq(contactId)
                                .or(CONTACT_NOTE_LINK.LEASE_ID.in(DSL.select(LEASE_PARTY.LEASE_ID).from(LEASE_PARTY)
                                        .where(LEASE_PARTY.CONTACT_ID.eq(contactId),
                                                LEASE_PARTY.ROLE.eq("TENANT")))))))
                .and(from == null ? DSL.noCondition() : CONTACT_NOTE.OCCURRED_AT.ge(
                        from.atStartOfDay(TimeConfig.BUSINESS_ZONE).toOffsetDateTime()))
                .and(to == null ? DSL.noCondition() : CONTACT_NOTE.OCCURRED_AT.lt(
                        to.plusDays(1).atStartOfDay(TimeConfig.BUSINESS_ZONE).toOffsetDateTime()));
        long total = dsl.fetchCount(CONTACT_NOTE, where);
        var files = DSL.field(DSL.selectCount().from(DOCUMENT).where(DOCUMENT.CONTACT_NOTE_ID.eq(CONTACT_NOTE.ID)));
        List<EmailEntry> items = dsl.select(CONTACT_NOTE.ID, CONTACT_NOTE.OCCURRED_AT, CONTACT_NOTE.DIRECTION,
                        CONTACT_NOTE.SUBJECT, CONTACT_NOTE.EMAIL_FROM, CONTACT_NOTE.EMAIL_TO, files)
                .from(CONTACT_NOTE).where(where)
                .orderBy(CONTACT_NOTE.OCCURRED_AT.desc(), CONTACT_NOTE.ID.desc())
                .offset(query.offset()).limit(query.size())
                .fetch(r -> new EmailEntry(r.value1(), r.value2().toInstant(),
                        r.value3() == null ? null : Direction.valueOf(r.value3()), r.value4(), r.value5(), r.value6(),
                        links(r.value1()), r.value7()));
        return PageResponse.of(items, query, total);
    }

    /** A recipient proposed for an email: a contact with an email address (requirement 160). */
    record Recipient(long contactId, String name, String address) {

        @Override
        public String toString() {
            return "Recipient[contactId=" + contactId + ", redacted]";
        }
    }

    /** The contact, or the tenants of the lease, that have an email address. */
    List<Recipient> recipients(Long contactId, Long leaseId) {
        Condition who = contactId != null ? CONTACT.ID.eq(contactId)
                : CONTACT.ID.in(DSL.select(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                        .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT")));
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME, CONTACT.EMAIL).from(CONTACT)
                .where(who, CONTACT.EMAIL.isNotNull(), CONTACT.EMAIL.ne(""))
                .orderBy(CONTACT.DISPLAY_NAME).limit(20)
                .fetch(r -> new Recipient(r.value1(), r.value2(), r.value3()));
    }

    /** Contacts with this email address (case-insensitive), as proposal for an uploaded email. */
    List<NamedLink> contactsWithEmail(String email) {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT)
                .where(DSL.lower(CONTACT.EMAIL).eq(email.toLowerCase(java.util.Locale.ROOT)))
                .orderBy(CONTACT.ID).limit(5)
                .fetch(r -> new NamedLink(new Link(null, null, r.value1(), null), r.value2()));
    }

    /** The notes concerning the contact: their number, and the IDs of those that also concern another object. */
    record ContactNotes(int total, List<Long> shared) {
    }

    ContactNotes ofContact(long contactId) {
        List<Long> ids = noteIdsOfContact(contactId);
        List<Long> shared = ids.isEmpty() ? List.of() : dsl.selectDistinct(CONTACT_NOTE_LINK.NOTE_ID)
                .from(CONTACT_NOTE_LINK)
                .where(CONTACT_NOTE_LINK.NOTE_ID.in(ids),
                        CONTACT_NOTE_LINK.CONTACT_ID.isNull().or(CONTACT_NOTE_LINK.CONTACT_ID.ne(contactId)))
                .orderBy(CONTACT_NOTE_LINK.NOTE_ID)
                .fetch(CONTACT_NOTE_LINK.NOTE_ID);
        return new ContactNotes(ids.size(), shared);
    }

    List<Long> noteIdsOfContact(long contactId) {
        return dsl.selectDistinct(CONTACT_NOTE_LINK.NOTE_ID).from(CONTACT_NOTE_LINK)
                .where(CONTACT_NOTE_LINK.CONTACT_ID.eq(contactId)).fetch(CONTACT_NOTE_LINK.NOTE_ID);
    }

    // --- Timeline

    enum EntryType {
        NOTE,
        LETTER,
        EMAIL,
        DISPATCH
    }

    /** The object whose timeline is shown; exactly one is set. */
    record Scope(Long propertyId, Long unitId, Long contactId, Long leaseId, boolean direct) {
    }

    /**
     * One entry of the timeline: a note (with kind and direction), a letter (channel and PDF), an outgoing email
     * (status) or a dispatch (read count as "read/recipients").
     */
    record Entry(EntryType type, long id, Instant occurredAt, String subject, String summary, String noteKind,
            String direction, String status, Long documentId, String authorName, Boolean pinned) {

        Entry(EntryType type, long id, Instant occurredAt, String subject, String summary, String noteKind,
                String direction, String status, Long documentId, String authorName) {
            this(type, id, occurredAt, subject, summary, noteKind, direction, status, documentId, authorName, null);
        }

        @Override
        public String toString() {
            return "Entry[" + type + " " + id + ", redacted]";
        }
    }

    PageResponse<Entry> timeline(Scope scope, Set<EntryType> types, PageQuery query) {
        String pattern = query.containsPattern();
        int limit = (int) Math.min(query.offset() + query.size(), Integer.MAX_VALUE);
        List<Entry> entries = new ArrayList<>();
        long total = 0;
        if (types.contains(EntryType.NOTE)) {
            Condition where = noteScope(scope).and(pattern == null ? DSL.noCondition()
                    : CONTACT_NOTE.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE)
                            .or(CONTACT_NOTE.BODY.likeIgnoreCase(pattern, LIKE_ESCAPE)));
            total += dsl.fetchCount(CONTACT_NOTE, where);
            // Requirement 125: pinned at the object of the page (null when the note is linked to a part of it only).
            Field<OffsetDateTime> pinnedAt = DSL.field(DSL.select(CONTACT_NOTE_LINK.PINNED_AT)
                    .from(CONTACT_NOTE_LINK).where(CONTACT_NOTE_LINK.NOTE_ID.eq(CONTACT_NOTE.ID), objectLink(scope))
                    .limit(1));
            Field<Boolean> linked = DSL.field(DSL.exists(DSL.selectOne().from(CONTACT_NOTE_LINK)
                    .where(CONTACT_NOTE_LINK.NOTE_ID.eq(CONTACT_NOTE.ID), objectLink(scope))));
            entries.addAll(dsl.select(CONTACT_NOTE.ID, CONTACT_NOTE.OCCURRED_AT, CONTACT_NOTE.SUBJECT,
                            DSL.substring(CONTACT_NOTE.BODY, 1, SUMMARY_LENGTH), CONTACT_NOTE.KIND,
                            CONTACT_NOTE.DIRECTION, APP_USER.DISPLAY_NAME, linked, pinnedAt)
                    .from(CONTACT_NOTE).leftJoin(APP_USER).on(APP_USER.ID.eq(CONTACT_NOTE.CREATED_BY))
                    .where(where).orderBy(CONTACT_NOTE.OCCURRED_AT.desc(), CONTACT_NOTE.ID.desc()).limit(limit)
                    .fetch(r -> new Entry(EntryType.NOTE, r.value1(), r.value2().toInstant(), r.value3(),
                            r.value4(), r.value5(), r.value6(), null, null, r.value7(),
                            Boolean.TRUE.equals(r.value8()) ? r.value9() != null : null)));
        }
        Condition leases = leaseScope(scope);
        if (types.contains(EntryType.LETTER)) {
            Condition where = DSL.or(leases == null ? DSL.falseCondition() : LETTER.LEASE_ID.in(leaseIds(leases)),
                            scope.contactId() == null ? DSL.falseCondition()
                                    : LETTER.CONTACT_ID.eq(scope.contactId()))
                    .and(pattern == null ? DSL.noCondition() : LETTER.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE));
            total += dsl.fetchCount(LETTER, where);
            entries.addAll(dsl.select(LETTER.ID, LETTER.CREATED_AT, LETTER.SUBJECT, LETTER.CHANNEL,
                            LETTER.DOCUMENT_ID, APP_USER.DISPLAY_NAME)
                    .from(LETTER).leftJoin(APP_USER).on(APP_USER.ID.eq(LETTER.CREATED_BY))
                    .where(where).orderBy(LETTER.CREATED_AT.desc(), LETTER.ID.desc()).limit(limit)
                    .fetch(r -> new Entry(EntryType.LETTER, r.value1(), r.value2().toInstant(), r.value3(), null,
                            null, null, r.value4(), r.value5(), r.value6())));
        }
        if (types.contains(EntryType.EMAIL)) {
            // Emails of letters are shown with their letter.
            Condition where = DSL.or(leases == null ? DSL.falseCondition()
                                    : OUTGOING_EMAIL.LEASE_ID.in(leaseIds(leases)),
                            scope.contactId() == null ? DSL.falseCondition()
                                    : OUTGOING_EMAIL.CONTACT_ID.eq(scope.contactId()))
                    .and(OUTGOING_EMAIL.SOURCE.ne(EmailSource.LETTER.name()))
                    .and(pattern == null ? DSL.noCondition()
                            : OUTGOING_EMAIL.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE));
            total += dsl.fetchCount(OUTGOING_EMAIL, where);
            entries.addAll(dsl.select(OUTGOING_EMAIL.ID, OUTGOING_EMAIL.CREATED_AT, OUTGOING_EMAIL.SUBJECT,
                            OUTGOING_EMAIL.STATUS, APP_USER.DISPLAY_NAME)
                    .from(OUTGOING_EMAIL).leftJoin(APP_USER).on(APP_USER.ID.eq(OUTGOING_EMAIL.CREATED_BY))
                    .where(where).orderBy(OUTGOING_EMAIL.CREATED_AT.desc(), OUTGOING_EMAIL.ID.desc()).limit(limit)
                    .fetch(r -> new Entry(EntryType.EMAIL, r.value1(), r.value2().toInstant(), r.value3(), null,
                            null, null, r.value4(), null, r.value5())));
        }
        if (types.contains(EntryType.DISPATCH)) {
            Condition where = dispatchScope(scope, leases)
                    .and(pattern == null ? DSL.noCondition()
                            : DOCUMENT_DISPATCH.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE));
            total += dsl.fetchCount(DOCUMENT_DISPATCH, where);
            Field<Integer> recipients = DSL.field(DSL.selectCount().from(DOCUMENT_DISPATCH_RECIPIENT)
                    .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID)));
            Field<Integer> readers = DSL.field(DSL.selectCount().from(DOCUMENT_DISPATCH_RECIPIENT)
                    .where(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID.eq(DOCUMENT_DISPATCH.ID),
                            DOCUMENT_DISPATCH_RECIPIENT.READ_AT.isNotNull()));
            entries.addAll(dsl.select(DOCUMENT_DISPATCH.ID, DOCUMENT_DISPATCH.SENT_AT, DOCUMENT_DISPATCH.SUBJECT,
                            DSL.substring(DOCUMENT_DISPATCH.NOTE, 1, SUMMARY_LENGTH), readers, recipients,
                            DOCUMENT_DISPATCH.WITHDRAWN_AT, APP_USER.DISPLAY_NAME)
                    .from(DOCUMENT_DISPATCH).leftJoin(APP_USER).on(APP_USER.ID.eq(DOCUMENT_DISPATCH.SENT_BY))
                    .where(where).orderBy(DOCUMENT_DISPATCH.SENT_AT.desc(), DOCUMENT_DISPATCH.ID.desc()).limit(limit)
                    .fetch(r -> new Entry(EntryType.DISPATCH, r.value1(), r.value2().toInstant(), r.value3(),
                            r.value4(), null, null,
                            r.value7() != null ? "WITHDRAWN" : r.value5() + "/" + r.value6(), null, r.value8())));
        }
        List<Entry> page = entries.stream()
                .sorted(Comparator.comparing(Entry::occurredAt).reversed()
                        .thenComparing(Comparator.comparing(Entry::id).reversed()))
                .skip(query.offset()).limit(query.size()).toList();
        return PageResponse.of(page, query, total);
    }

    /** The link of a note to exactly the object of the scope (requirement 125). */
    private static Condition objectLink(Scope scope) {
        if (scope.propertyId() != null) {
            return CONTACT_NOTE_LINK.PROPERTY_ID.eq(scope.propertyId());
        }
        if (scope.unitId() != null) {
            return CONTACT_NOTE_LINK.UNIT_ID.eq(scope.unitId());
        }
        if (scope.contactId() != null) {
            return CONTACT_NOTE_LINK.CONTACT_ID.eq(scope.contactId());
        }
        return CONTACT_NOTE_LINK.LEASE_ID.eq(scope.leaseId());
    }

    // --- Notes card (requirement 125)

    /** A note on the card of an object: pinned ones first. */
    record CardNote(long id, Instant occurredAt, String subject, String summary, String kind, String direction,
            String authorName, Instant pinnedAt) {

        @Override
        public String toString() {
            return "CardNote[" + id + ", redacted]";
        }
    }

    /** The pinned notes of the object (newest pin first) and its newest notes that are not pinned. */
    List<CardNote> card(Scope scope, int recent) {
        List<CardNote> notes = new ArrayList<>(cardSelect(scope).where(CONTACT_NOTE_LINK.PINNED_AT.isNotNull())
                .orderBy(CONTACT_NOTE_LINK.PINNED_AT.desc()).fetch(this::cardNote));
        notes.addAll(cardSelect(scope).where(CONTACT_NOTE_LINK.PINNED_AT.isNull())
                .orderBy(CONTACT_NOTE.OCCURRED_AT.desc(), CONTACT_NOTE.ID.desc()).limit(recent)
                .fetch(this::cardNote));
        return notes;
    }

    /** A new select for each query: jOOQ's where() changes the select it is called on. */
    private org.jooq.SelectOnConditionStep<Record8<Long, OffsetDateTime, String, String, String, String, String,
            OffsetDateTime>> cardSelect(Scope scope) {
        return dsl.select(CONTACT_NOTE.ID, CONTACT_NOTE.OCCURRED_AT, CONTACT_NOTE.SUBJECT,
                        DSL.substring(CONTACT_NOTE.BODY, 1, SUMMARY_LENGTH), CONTACT_NOTE.KIND,
                        CONTACT_NOTE.DIRECTION, APP_USER.DISPLAY_NAME, CONTACT_NOTE_LINK.PINNED_AT)
                .from(CONTACT_NOTE)
                .join(CONTACT_NOTE_LINK).on(CONTACT_NOTE_LINK.NOTE_ID.eq(CONTACT_NOTE.ID), objectLink(scope))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(CONTACT_NOTE.CREATED_BY));
    }

    private CardNote cardNote(Record8<Long, OffsetDateTime, String, String, String, String, String,
            OffsetDateTime> r) {
        return new CardNote(r.value1(), r.value2().toInstant(), r.value3(), r.value4(), r.value5(), r.value6(),
                r.value7(), r.value8() == null ? null : r.value8().toInstant());
    }

    int pinnedCount(Scope scope) {
        return dsl.fetchCount(CONTACT_NOTE_LINK, objectLink(scope).and(CONTACT_NOTE_LINK.PINNED_AT.isNotNull()));
    }

    /** Pins or unpins the note at the object; false if the note does not concern the object. */
    boolean pin(long noteId, Scope scope, OffsetDateTime pinnedAt) {
        return dsl.update(CONTACT_NOTE_LINK).set(CONTACT_NOTE_LINK.PINNED_AT, pinnedAt)
                .where(CONTACT_NOTE_LINK.NOTE_ID.eq(noteId), objectLink(scope)).execute() > 0;
    }

    /** Notes linked to the object; without "direct" also those of its units and leases. */
    private Condition noteScope(Scope scope) {
        List<Condition> links = new ArrayList<>();
        if (scope.propertyId() != null) {
            links.add(CONTACT_NOTE_LINK.PROPERTY_ID.eq(scope.propertyId()));
            if (!scope.direct()) {
                links.add(CONTACT_NOTE_LINK.UNIT_ID.in(DSL.select(UNIT.ID).from(UNIT).join(BUILDING)
                        .on(BUILDING.ID.eq(UNIT.BUILDING_ID)).where(BUILDING.PROPERTY_ID.eq(scope.propertyId()))));
            }
        }
        if (scope.unitId() != null) {
            links.add(CONTACT_NOTE_LINK.UNIT_ID.eq(scope.unitId()));
        }
        if (scope.contactId() != null) {
            links.add(CONTACT_NOTE_LINK.CONTACT_ID.eq(scope.contactId()));
        }
        if (scope.leaseId() != null) {
            links.add(CONTACT_NOTE_LINK.LEASE_ID.eq(scope.leaseId()));
        }
        Condition leases = leaseScope(scope);
        if (!scope.direct() && leases != null && scope.leaseId() == null) {
            links.add(CONTACT_NOTE_LINK.LEASE_ID.in(leaseIds(leases)));
        }
        return CONTACT_NOTE.ID.in(DSL.select(CONTACT_NOTE_LINK.NOTE_ID).from(CONTACT_NOTE_LINK)
                .where(DSL.or(links)));
    }

    /** The leases whose letters and emails belong to the timeline; null for none. */
    private static Condition leaseScope(Scope scope) {
        if (scope.leaseId() != null) {
            return LEASE.ID.eq(scope.leaseId());
        }
        if (scope.direct()) {
            return null;
        }
        if (scope.propertyId() != null) {
            return LEASE.PROPERTY_ID.eq(scope.propertyId());
        }
        if (scope.unitId() != null) {
            return LEASE.ID.in(DSL.select(LEASE_UNIT.LEASE_ID).from(LEASE_UNIT)
                    .where(LEASE_UNIT.UNIT_ID.eq(scope.unitId())));
        }
        return LEASE.ID.in(DSL.select(LEASE_PARTY.LEASE_ID).from(LEASE_PARTY)
                .where(LEASE_PARTY.CONTACT_ID.eq(scope.contactId())));
    }

    private static SelectConditionStep<org.jooq.Record1<Long>> leaseIds(Condition leases) {
        return DSL.select(LEASE.ID).from(LEASE).where(leases);
    }

    private static Condition dispatchScope(Scope scope, Condition leases) {
        if (scope.propertyId() != null) {
            return DOCUMENT_DISPATCH.PROPERTY_ID.eq(scope.propertyId());
        }
        Condition recipients;
        if (scope.contactId() != null) {
            recipients = DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID.eq(scope.contactId());
        } else if (leases == null) {
            return DSL.falseCondition();
        } else {
            recipients = DOCUMENT_DISPATCH_RECIPIENT.LEASE_ID.in(leaseIds(leases))
                    .or(DOCUMENT_DISPATCH_RECIPIENT.CONTACT_ID.in(DSL.select(LEASE_PARTY.CONTACT_ID)
                            .from(LEASE_PARTY).where(LEASE_PARTY.LEASE_ID.in(leaseIds(leases)))));
        }
        return DOCUMENT_DISPATCH.ID.in(DSL.select(DOCUMENT_DISPATCH_RECIPIENT.DISPATCH_ID)
                .from(DOCUMENT_DISPATCH_RECIPIENT).where(recipients));
    }

    private static Condition matches(Link link) {
        return link.propertyId() != null ? CONTACT_NOTE_LINK.PROPERTY_ID.eq(link.propertyId())
                : link.unitId() != null ? CONTACT_NOTE_LINK.UNIT_ID.eq(link.unitId())
                : link.contactId() != null ? CONTACT_NOTE_LINK.CONTACT_ID.eq(link.contactId())
                : CONTACT_NOTE_LINK.LEASE_ID.eq(link.leaseId());
    }

    private static NoteData data(Record r) {
        String direction = r.get(CONTACT_NOTE.DIRECTION);
        return new NoteData(NoteKind.valueOf(r.get(CONTACT_NOTE.KIND)),
                direction == null ? null : Direction.valueOf(direction), r.get(CONTACT_NOTE.OCCURRED_AT).toInstant(),
                r.get(CONTACT_NOTE.SUBJECT), r.get(CONTACT_NOTE.BODY), r.get(CONTACT_NOTE.EMAIL_FROM),
                r.get(CONTACT_NOTE.EMAIL_TO), r.get(CONTACT_NOTE.TASK_ID));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
