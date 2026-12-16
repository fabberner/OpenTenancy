package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.language.DocumentLanguage;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** The email outbox (ADR-014). Requires the tenant to be bound (row-level security). */
@Repository
class EmailRepository {

    private static final SortOptions SORT = SortOptions.of(Map.of("createdAt", OUTGOING_EMAIL.CREATED_AT),
            "createdAt", OUTGOING_EMAIL.ID);

    private final DSLContext dsl;

    EmailRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** An email with its delivery state; recipients, subject and text are personal data. */
    record Email(long id, EmailSource source, long sourceId, Long leaseId, String leaseReference, Long contactId,
            String contactName, List<String> recipients, String subject, String text, List<Long> attachmentIds,
            EmailStatus status, int attempts, String lastError, Instant createdAt, Instant sentAt, int version,
            Long createdBy) {

        @Override
        public String toString() {
            return "Email[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record NewEmail(EmailSource source, long sourceId, Long leaseId, Long contactId, List<String> recipients,
            String subject, String text, List<Long> attachmentIds) {

        @Override
        public String toString() {
            return "NewEmail[source=" + source + ", sourceId=" + sourceId + ", redacted]";
        }
    }

    record Filter(EmailStatus status, EmailSource source, Long sourceId, Long leaseId, Long contactId) {
    }

    /** Adds a calendar invitation (.ics text) to a queued email (requirement 177). */
    void setCalendar(long id, String calendar) {
        dsl.update(OUTGOING_EMAIL).set(OUTGOING_EMAIL.CALENDAR, calendar).where(OUTGOING_EMAIL.ID.eq(id)).execute();
    }

    java.util.Optional<String> calendar(long id) {
        return dsl.select(OUTGOING_EMAIL.CALENDAR).from(OUTGOING_EMAIL).where(OUTGOING_EMAIL.ID.eq(id))
                .fetchOptional(OUTGOING_EMAIL.CALENDAR).filter(c -> c != null && !c.isBlank());
    }

    long insert(NewEmail e) {
        return dsl.insertInto(OUTGOING_EMAIL)
                .set(OUTGOING_EMAIL.SOURCE, e.source().name())
                .set(OUTGOING_EMAIL.SOURCE_ID, e.sourceId())
                .set(OUTGOING_EMAIL.LEASE_ID, e.leaseId())
                .set(OUTGOING_EMAIL.CONTACT_ID, e.contactId())
                .set(OUTGOING_EMAIL.RECIPIENTS, String.join(", ", e.recipients()))
                .set(OUTGOING_EMAIL.SUBJECT, e.subject())
                .set(OUTGOING_EMAIL.TEXT, e.text())
                // The language the email was written in (requirement 057).
                .set(OUTGOING_EMAIL.LANGUAGE, DocumentLanguage.current().code())
                .set(OUTGOING_EMAIL.ATTACHMENT_IDS, e.attachmentIds().toArray(Long[]::new))
                .returning(OUTGOING_EMAIL.ID).fetchSingle(OUTGOING_EMAIL.ID);
    }

    /** Emails of letters and documents; invitations of colleagues belong to the user administration (022). */
    PageResponse<Email> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(OUTGOING_EMAIL.SOURCE.ne(EmailSource.INVITATION.name()));
        if (filter.status() != null) {
            conditions.add(OUTGOING_EMAIL.STATUS.eq(filter.status().name()));
        }
        if (filter.source() != null) {
            conditions.add(OUTGOING_EMAIL.SOURCE.eq(filter.source().name()));
        }
        if (filter.sourceId() != null) {
            conditions.add(OUTGOING_EMAIL.SOURCE_ID.eq(filter.sourceId()));
        }
        if (filter.leaseId() != null) {
            conditions.add(OUTGOING_EMAIL.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.contactId() != null) {
            conditions.add(OUTGOING_EMAIL.CONTACT_ID.eq(filter.contactId()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            // Requirement 134: search the outbox by subject and recipient.
            conditions.add(DSL.or(OUTGOING_EMAIL.SUBJECT.likeIgnoreCase(pattern, '\\'),
                    OUTGOING_EMAIL.RECIPIENTS.likeIgnoreCase(pattern, '\\')));
        }
        Condition where = DSL.and(conditions);
        List<Email> items = select().where(where).orderBy(SORT.orderBy(query.sort() == null ? "createdAt,desc"
                : query.sort())).limit(query.size()).offset(query.offset()).fetch(EmailRepository::toEmail);
        return PageResponse.of(items, query, dsl.fetchCount(OUTGOING_EMAIL, where));
    }

    Optional<Email> find(long id) {
        return select().where(OUTGOING_EMAIL.ID.eq(id)).fetchOptional(EmailRepository::toEmail);
    }

    /** The email if it is queued and due. */
    Optional<Email> findDue(long id, Instant now) {
        return select().where(OUTGOING_EMAIL.ID.eq(id), OUTGOING_EMAIL.STATUS.eq(EmailStatus.QUEUED.name()),
                OUTGOING_EMAIL.NEXT_ATTEMPT_AT.le(utc(now))).fetchOptional(EmailRepository::toEmail);
    }

    List<Long> dueIds(Instant now, int limit) {
        return dsl.select(OUTGOING_EMAIL.ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.STATUS.eq(EmailStatus.QUEUED.name()), OUTGOING_EMAIL.NEXT_ATTEMPT_AT.le(utc(now)))
                .orderBy(OUTGOING_EMAIL.NEXT_ATTEMPT_AT, OUTGOING_EMAIL.ID).limit(limit)
                .fetch(Record1::value1);
    }

    void markSent(long id, Instant sentAt) {
        dsl.update(OUTGOING_EMAIL)
                .set(OUTGOING_EMAIL.STATUS, EmailStatus.SENT.name())
                .set(OUTGOING_EMAIL.ATTEMPTS, OUTGOING_EMAIL.ATTEMPTS.plus(1))
                .set(OUTGOING_EMAIL.SENT_AT, utc(sentAt))
                .set(OUTGOING_EMAIL.LAST_ERROR, (String) null)
                .where(OUTGOING_EMAIL.ID.eq(id)).execute();
    }

    /** Records a failed attempt: queued again at {@code nextAttempt}, or FAILED without one. */
    void markAttemptFailed(long id, String error, Instant nextAttempt) {
        dsl.update(OUTGOING_EMAIL)
                .set(OUTGOING_EMAIL.STATUS, nextAttempt == null ? EmailStatus.FAILED.name() : EmailStatus.QUEUED.name())
                .set(OUTGOING_EMAIL.ATTEMPTS, OUTGOING_EMAIL.ATTEMPTS.plus(1))
                .set(OUTGOING_EMAIL.NEXT_ATTEMPT_AT, nextAttempt == null ? OUTGOING_EMAIL.NEXT_ATTEMPT_AT
                        : DSL.val(utc(nextAttempt)))
                .set(OUTGOING_EMAIL.LAST_ERROR, error)
                .where(OUTGOING_EMAIL.ID.eq(id)).execute();
    }

    /** The records whose latest email failed, or is still tried after several failed attempts. */
    Set<Long> undelivered(EmailSource source, Collection<Long> sourceIds) {
        var latest = dsl.select(OUTGOING_EMAIL.SOURCE_ID, OUTGOING_EMAIL.STATUS, OUTGOING_EMAIL.ATTEMPTS)
                .distinctOn(OUTGOING_EMAIL.SOURCE_ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.SOURCE.eq(source.name()), OUTGOING_EMAIL.SOURCE_ID.in(sourceIds))
                .orderBy(OUTGOING_EMAIL.SOURCE_ID, OUTGOING_EMAIL.ID.desc()).asTable("latest");
        Field<String> status = latest.field(OUTGOING_EMAIL.STATUS);
        return dsl.select(latest.field(OUTGOING_EMAIL.SOURCE_ID)).from(latest)
                .where(status.eq(EmailStatus.FAILED.name()).or(status.eq(EmailStatus.QUEUED.name())
                        .and(latest.field(OUTGOING_EMAIL.ATTEMPTS).ge(EmailFailure.OVERDUE_ATTEMPTS))))
                .fetchSet(Record1::value1);
    }

    /** Queues a failed email again with fresh attempts. */
    boolean retry(long id, int expectedVersion, Instant now) {
        return dsl.update(OUTGOING_EMAIL)
                .set(OUTGOING_EMAIL.STATUS, EmailStatus.QUEUED.name())
                .set(OUTGOING_EMAIL.ATTEMPTS, 0)
                .set(OUTGOING_EMAIL.NEXT_ATTEMPT_AT, utc(now))
                .where(OUTGOING_EMAIL.ID.eq(id), OUTGOING_EMAIL.VERSION.eq(expectedVersion)).execute() == 1;
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(OUTGOING_EMAIL.fields()).select(LEASE.REFERENCE, CONTACT.DISPLAY_NAME)
                .from(OUTGOING_EMAIL)
                .leftJoin(LEASE).on(LEASE.ID.eq(OUTGOING_EMAIL.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(OUTGOING_EMAIL.CONTACT_ID));
    }

    private static Email toEmail(Record r) {
        return new Email(r.get(OUTGOING_EMAIL.ID), EmailSource.valueOf(r.get(OUTGOING_EMAIL.SOURCE)),
                r.get(OUTGOING_EMAIL.SOURCE_ID), r.get(OUTGOING_EMAIL.LEASE_ID), r.get(LEASE.REFERENCE),
                r.get(OUTGOING_EMAIL.CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                Arrays.stream(r.get(OUTGOING_EMAIL.RECIPIENTS).split(",")).map(String::strip)
                        .filter(s -> !s.isEmpty()).toList(),
                r.get(OUTGOING_EMAIL.SUBJECT), r.get(OUTGOING_EMAIL.TEXT),
                Arrays.asList(r.get(OUTGOING_EMAIL.ATTACHMENT_IDS)),
                EmailStatus.valueOf(r.get(OUTGOING_EMAIL.STATUS)), r.get(OUTGOING_EMAIL.ATTEMPTS),
                r.get(OUTGOING_EMAIL.LAST_ERROR), r.get(OUTGOING_EMAIL.CREATED_AT).toInstant(),
                r.get(OUTGOING_EMAIL.SENT_AT) == null ? null : r.get(OUTGOING_EMAIL.SENT_AT).toInstant(),
                r.get(OUTGOING_EMAIL.VERSION), r.get(OUTGOING_EMAIL.CREATED_BY));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
