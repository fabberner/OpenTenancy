package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.LETTER_TEMPLATE;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.RENT_INCREASE;
import static org.opentenancy.jooq.Tables.TICKET;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.time.TimeConfig;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Written letters (requirement 019). Requires the tenant to be bound (row-level security). */
@Repository
class LetterRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final SortOptions SORT = SortOptions.of(Map.of("createdAt", LETTER.CREATED_AT), "createdAt",
            LETTER.ID);
    /** Delivery state of the letter's latest email. */
    private static final Field<String> EMAIL_STATUS = DSL.field(DSL.select(OUTGOING_EMAIL.STATUS).from(OUTGOING_EMAIL)
            .where(OUTGOING_EMAIL.SOURCE.eq(EmailSource.LETTER.name()), OUTGOING_EMAIL.SOURCE_ID.eq(LETTER.ID))
            .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1)).as("email_status");
    /** The same delivery state, unaliased for conditions. */
    private static final Field<String> EMAIL_STATUS_VALUE = DSL.field(DSL.select(OUTGOING_EMAIL.STATUS)
            .from(OUTGOING_EMAIL)
            .where(OUTGOING_EMAIL.SOURCE.eq(EmailSource.LETTER.name()), OUTGOING_EMAIL.SOURCE_ID.eq(LETTER.ID))
            .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1));
    private static final Field<Long> EMAIL_ID = DSL.field(DSL.select(OUTGOING_EMAIL.ID).from(OUTGOING_EMAIL)
            .where(OUTGOING_EMAIL.SOURCE.eq(EmailSource.LETTER.name()), OUTGOING_EMAIL.SOURCE_ID.eq(LETTER.ID))
            .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1)).as("email_id");

    private final DSLContext dsl;

    LetterRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Channel {
        POST,
        EMAIL
    }

    /** A written letter; subject and body are personal data. */
    record Letter(long id, Long templateId, String templateName, Long leaseId, String leaseReference, Long contactId,
            String contactName, Long ticketId, Long rentIncreaseId, String subject, String body, Channel channel,
            Long documentId, Long emailId, EmailStatus emailStatus, Instant createdAt, String authorName,
            String language, Long germanCopyDocumentId) {

        @Override
        public String toString() {
            return "Letter[id=" + id + ", channel=" + channel + ", redacted]";
        }
    }

    record NewLetter(Long templateId, Long leaseId, Long contactId, Long ticketId, Long rentIncreaseId,
            String subject, String body, Channel channel, Long documentId, String language,
            Long germanCopyDocumentId) {

        @Override
        public String toString() {
            return "NewLetter[templateId=" + templateId + ", channel=" + channel + ", redacted]";
        }
    }

    /**
     * The filters of the list (requirement 218): the contact also finds the letters to leases in which it is a tenant;
     * the property finds the letters of its leases, tickets and rent increases; {@code from} and {@code to} are dates
     * of Europe/Berlin, both included. {@code emailStatus}: only email letters whose latest email has this delivery
     * status, post letters drop out (requirement 221, decision 634).
     */
    record Filter(Long leaseId, Long contactId, Long ticketId, Long rentIncreaseId, Channel channel, Long propertyId,
            LocalDate from, LocalDate to, EmailStatus emailStatus) {
    }

    long insert(NewLetter l) {
        return dsl.insertInto(LETTER)
                .set(LETTER.TEMPLATE_ID, l.templateId())
                .set(LETTER.LEASE_ID, l.leaseId())
                .set(LETTER.CONTACT_ID, l.contactId())
                .set(LETTER.TICKET_ID, l.ticketId())
                .set(LETTER.RENT_INCREASE_ID, l.rentIncreaseId())
                .set(LETTER.SUBJECT, l.subject())
                .set(LETTER.BODY, l.body())
                .set(LETTER.CHANNEL, l.channel().name())
                .set(LETTER.DOCUMENT_ID, l.documentId())
                .set(LETTER.LANGUAGE, l.language())
                .set(LETTER.GERMAN_COPY_DOCUMENT_ID, l.germanCopyDocumentId())
                .returning(LETTER.ID).fetchSingle(LETTER.ID);
    }

    Optional<Letter> find(long id) {
        return select().where(LETTER.ID.eq(id)).fetchOptional(LetterRepository::toLetter);
    }

    boolean existsForIncrease(long rentIncreaseId) {
        return dsl.fetchExists(LETTER, LETTER.RENT_INCREASE_ID.eq(rentIncreaseId));
    }

    List<Letter> findAll(List<Long> ids) {
        return select().where(LETTER.ID.in(ids)).orderBy(LETTER.ID).fetch(LetterRepository::toLetter);
    }

    PageResponse<Letter> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.leaseId() != null) {
            conditions.add(LETTER.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.contactId() != null) {
            conditions.add(LETTER.CONTACT_ID.eq(filter.contactId()).or(LETTER.LEASE_ID.in(
                    DSL.select(LEASE_PARTY.LEASE_ID).from(LEASE_PARTY).where(
                            LEASE_PARTY.CONTACT_ID.eq(filter.contactId()), LEASE_PARTY.ROLE.eq("TENANT")))));
        }
        if (filter.propertyId() != null) {
            conditions.add(propertyCondition(filter.propertyId()));
        }
        if (filter.from() != null) {
            conditions.add(LETTER.CREATED_AT.ge(filter.from().atStartOfDay(TimeConfig.BUSINESS_ZONE)
                    .toOffsetDateTime()));
        }
        if (filter.to() != null) {
            conditions.add(LETTER.CREATED_AT.lt(filter.to().plusDays(1).atStartOfDay(TimeConfig.BUSINESS_ZONE)
                    .toOffsetDateTime()));
        }
        if (filter.ticketId() != null) {
            conditions.add(LETTER.TICKET_ID.eq(filter.ticketId()));
        }
        if (filter.rentIncreaseId() != null) {
            conditions.add(LETTER.RENT_INCREASE_ID.eq(filter.rentIncreaseId()));
        }
        if (filter.channel() != null) {
            conditions.add(LETTER.CHANNEL.eq(filter.channel().name()));
        }
        if (filter.emailStatus() != null) {
            conditions.add(LETTER.CHANNEL.eq(Channel.EMAIL.name()));
            conditions.add(EMAIL_STATUS_VALUE.eq(filter.emailStatus().name()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(LETTER.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    LEASE.REFERENCE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        List<Letter> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort() == null ? "createdAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(LetterRepository::toLetter);
        long total = dsl.fetchCount(DSL.selectOne().from(LETTER)
                .leftJoin(LEASE).on(LEASE.ID.eq(LETTER.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(LETTER.CONTACT_ID)).where(where));
        return PageResponse.of(items, query, total);
    }

    /** A letter of the property's leases, tickets or rent increases; letters to a contact only have no property. */
    private static Condition propertyCondition(long propertyId) {
        return DSL.or(
                LETTER.LEASE_ID.in(DSL.select(LEASE.ID).from(LEASE).where(LEASE.PROPERTY_ID.eq(propertyId))),
                LETTER.TICKET_ID.in(DSL.select(TICKET.ID).from(TICKET).where(TICKET.PROPERTY_ID.eq(propertyId))),
                LETTER.RENT_INCREASE_ID.in(DSL.select(RENT_INCREASE.ID).from(RENT_INCREASE).join(LEASE)
                        .on(LEASE.ID.eq(RENT_INCREASE.LEASE_ID)).where(LEASE.PROPERTY_ID.eq(propertyId))));
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(LETTER.fields())
                .select(LETTER_TEMPLATE.NAME, LEASE.REFERENCE, CONTACT.DISPLAY_NAME, APP_USER.DISPLAY_NAME,
                        EMAIL_STATUS, EMAIL_ID)
                .from(LETTER)
                .leftJoin(LETTER_TEMPLATE).on(LETTER_TEMPLATE.ID.eq(LETTER.TEMPLATE_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(LETTER.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(LETTER.CONTACT_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(LETTER.CREATED_BY));
    }

    private static Letter toLetter(Record r) {
        String status = r.get(EMAIL_STATUS);
        return new Letter(r.get(LETTER.ID), r.get(LETTER.TEMPLATE_ID), r.get(LETTER_TEMPLATE.NAME),
                r.get(LETTER.LEASE_ID), r.get(LEASE.REFERENCE), r.get(LETTER.CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                r.get(LETTER.TICKET_ID), r.get(LETTER.RENT_INCREASE_ID), r.get(LETTER.SUBJECT), r.get(LETTER.BODY),
                Channel.valueOf(r.get(LETTER.CHANNEL)), r.get(LETTER.DOCUMENT_ID), r.get(EMAIL_ID),
                status == null ? null : EmailStatus.valueOf(status), r.get(LETTER.CREATED_AT).toInstant(),
                r.get(APP_USER.DISPLAY_NAME), r.get(LETTER.LANGUAGE), r.get(LETTER.GERMAN_COPY_DOCUMENT_ID));
    }
}
