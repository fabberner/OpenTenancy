package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONFIRMATION_RECIPIENT;
import static org.opentenancy.jooq.Tables.CONFIRMATION_REQUEST;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_CONTRACT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.jooq.Tables;
import org.opentenancy.jooq.tables.records.ConfirmationRecipientRecord;
import org.opentenancy.jooq.tables.records.ConfirmationRequestRecord;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Documents sent for confirmation and their recipients (requirement 185, decisions 531–535). */
@Repository
class ConfirmationRepository {

    enum Status {
        SENT,
        OPENED,
        CONFIRMED,
        DECLINED,
        EXPIRED,
        WITHDRAWN;

        boolean open() {
            return this == SENT || this == OPENED;
        }
    }

    record Request(long id, ConfirmationKind kind, long documentId, String documentHash, String title, Long leaseId,
            Long contactId, Long subjectId, String message, Instant createdAt, Instant withdrawnAt) {

        @Override
        public String toString() {
            return "Request[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    record Recipient(long id, long requestId, long contactId, String contactName, String tokenSecret, Status status,
            Instant sentAt, boolean emailed, Instant openedAt, Instant remindedAt, Instant answeredAt,
            String typedName, String declineReason, Long resultDocumentId) {

        @Override
        public String toString() {
            return "Recipient[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** What the recipient confirmed, for the proof page. Personal data. */
    record Answer(String typedName, String statement, String ipPrefix, String userAgent, String signature,
            Instant answeredAt) {

        @Override
        public String toString() {
            return "Answer[redacted]";
        }
    }

    record TokenOwner(long recipientId, long tenantId) {
    }

    record Party(long contactId, String name) {

        @Override
        public String toString() {
            return "Party[contactId=" + contactId + ", redacted]";
        }
    }

    record Management(String name, String email) {
    }

    private final DSLContext dsl;

    ConfirmationRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    long insertRequest(ConfirmationKind kind, long documentId, String documentHash, String title, Long leaseId,
            Long contactId, Long subjectId, String message) {
        return dsl.insertInto(CONFIRMATION_REQUEST)
                .set(CONFIRMATION_REQUEST.KIND, kind.name())
                .set(CONFIRMATION_REQUEST.DOCUMENT_ID, documentId)
                .set(CONFIRMATION_REQUEST.DOCUMENT_HASH, documentHash)
                .set(CONFIRMATION_REQUEST.TITLE, title)
                .set(CONFIRMATION_REQUEST.LEASE_ID, leaseId)
                .set(CONFIRMATION_REQUEST.CONTACT_ID, contactId)
                .set(CONFIRMATION_REQUEST.SUBJECT_ID, subjectId)
                .set(CONFIRMATION_REQUEST.MESSAGE, message)
                .returning(CONFIRMATION_REQUEST.ID).fetchSingle().getId();
    }

    long insertRecipient(long requestId, long contactId, String tokenHash, String tokenSecret, Instant sentAt) {
        return dsl.insertInto(CONFIRMATION_RECIPIENT)
                .set(CONFIRMATION_RECIPIENT.REQUEST_ID, requestId)
                .set(CONFIRMATION_RECIPIENT.CONTACT_ID, contactId)
                .set(CONFIRMATION_RECIPIENT.TOKEN_HASH, tokenHash)
                .set(CONFIRMATION_RECIPIENT.TOKEN_SECRET, tokenSecret)
                .set(CONFIRMATION_RECIPIENT.SENT_AT, utc(sentAt))
                .returning(CONFIRMATION_RECIPIENT.ID).fetchSingle().getId();
    }

    Optional<TokenOwner> byToken(String tokenHash) {
        return dsl.selectFrom(Tables.FIND_CONFIRMATION_BY_TOKEN(tokenHash))
                .fetchOptional(r -> new TokenOwner(r.getRecipientId(), r.getTenantId()));
    }

    Optional<Request> request(long id) {
        return dsl.selectFrom(CONFIRMATION_REQUEST).where(CONFIRMATION_REQUEST.ID.eq(id))
                .fetchOptional(ConfirmationRepository::request);
    }

    /** The user who sent the request. */
    Optional<Long> sender(long requestId) {
        return dsl.select(CONFIRMATION_REQUEST.CREATED_BY).from(CONFIRMATION_REQUEST)
                .where(CONFIRMATION_REQUEST.ID.eq(requestId)).fetchOptional(CONFIRMATION_REQUEST.CREATED_BY);
    }

    /** The requests of a lease or a contact, newest first. */
    List<Request> requests(Long leaseId, Long contactId) {
        Condition owner = leaseId != null ? CONFIRMATION_REQUEST.LEASE_ID.eq(leaseId)
                : CONFIRMATION_REQUEST.CONTACT_ID.eq(contactId);
        return dsl.selectFrom(CONFIRMATION_REQUEST).where(owner).orderBy(CONFIRMATION_REQUEST.ID.desc())
                .fetch(ConfirmationRepository::request);
    }

    List<Recipient> recipients(Collection<Long> requestIds) {
        return recipientSelect().where(CONFIRMATION_RECIPIENT.REQUEST_ID.in(requestIds))
                .orderBy(CONFIRMATION_RECIPIENT.ID).fetch(r -> recipient(r.value1(), r.value2()));
    }

    Optional<Recipient> recipient(long id) {
        return recipientSelect().where(CONFIRMATION_RECIPIENT.ID.eq(id))
                .fetchOptional(r -> recipient(r.value1(), r.value2()));
    }

    /** The open recipients of a contact, for the portal. */
    List<Recipient> openOfContact(long contactId) {
        return recipientSelect().where(CONFIRMATION_RECIPIENT.CONTACT_ID.eq(contactId),
                        CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()))
                .orderBy(CONFIRMATION_RECIPIENT.ID.desc()).fetch(r -> recipient(r.value1(), r.value2()));
    }

    /** Open recipients sent before the instant: to remind (not reminded yet) or to expire. */
    List<Recipient> openSentBefore(Instant before, boolean notReminded) {
        return recipientSelect().where(CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()),
                        CONFIRMATION_RECIPIENT.SENT_AT.lt(utc(before)),
                        notReminded ? CONFIRMATION_RECIPIENT.REMINDED_AT.isNull() : DSL.noCondition())
                .orderBy(CONFIRMATION_RECIPIENT.ID).fetch(r -> recipient(r.value1(), r.value2()));
    }

    void markOpened(long id, Instant at) {
        dsl.update(CONFIRMATION_RECIPIENT).set(CONFIRMATION_RECIPIENT.STATUS, Status.OPENED.name())
                .set(CONFIRMATION_RECIPIENT.OPENED_AT, utc(at))
                .where(CONFIRMATION_RECIPIENT.ID.eq(id), CONFIRMATION_RECIPIENT.STATUS.eq(Status.SENT.name()))
                .execute();
    }

    void markEmailed(long id) {
        dsl.update(CONFIRMATION_RECIPIENT).set(CONFIRMATION_RECIPIENT.EMAILED, true)
                .where(CONFIRMATION_RECIPIENT.ID.eq(id)).execute();
    }

    void markReminded(long id, Instant at) {
        dsl.update(CONFIRMATION_RECIPIENT).set(CONFIRMATION_RECIPIENT.REMINDED_AT, utc(at))
                .where(CONFIRMATION_RECIPIENT.ID.eq(id)).execute();
    }

    /** Sets the status of open recipients; returns whether the recipient was open. */
    boolean close(long id, Status status) {
        return dsl.update(CONFIRMATION_RECIPIENT).set(CONFIRMATION_RECIPIENT.STATUS, status.name())
                .where(CONFIRMATION_RECIPIENT.ID.eq(id),
                        CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()))
                .execute() == 1;
    }

    void withdraw(long requestId, Instant at) {
        dsl.update(CONFIRMATION_REQUEST).set(CONFIRMATION_REQUEST.WITHDRAWN_AT, utc(at))
                .where(CONFIRMATION_REQUEST.ID.eq(requestId)).execute();
        dsl.update(CONFIRMATION_RECIPIENT).set(CONFIRMATION_RECIPIENT.STATUS, Status.WITHDRAWN.name())
                .where(CONFIRMATION_RECIPIENT.REQUEST_ID.eq(requestId),
                        CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()))
                .execute();
    }

    /** A new link for the recipient: the old one stops working, the period starts again. */
    void renew(long id, String tokenHash, String tokenSecret, Instant sentAt) {
        dsl.update(CONFIRMATION_RECIPIENT)
                .set(CONFIRMATION_RECIPIENT.TOKEN_HASH, tokenHash)
                .set(CONFIRMATION_RECIPIENT.TOKEN_SECRET, tokenSecret)
                .set(CONFIRMATION_RECIPIENT.STATUS, Status.SENT.name())
                .set(CONFIRMATION_RECIPIENT.SENT_AT, utc(sentAt))
                .set(CONFIRMATION_RECIPIENT.EMAILED, false)
                .setNull(CONFIRMATION_RECIPIENT.OPENED_AT)
                .setNull(CONFIRMATION_RECIPIENT.REMINDED_AT)
                .setNull(CONFIRMATION_RECIPIENT.ANSWERED_AT)
                .setNull(CONFIRMATION_RECIPIENT.DECLINE_REASON)
                .where(CONFIRMATION_RECIPIENT.ID.eq(id)).execute();
    }

    boolean confirm(long id, Answer answer, long resultDocumentId) {
        return dsl.update(CONFIRMATION_RECIPIENT)
                .set(CONFIRMATION_RECIPIENT.STATUS, Status.CONFIRMED.name())
                .set(CONFIRMATION_RECIPIENT.ANSWERED_AT, utc(answer.answeredAt()))
                .set(CONFIRMATION_RECIPIENT.TYPED_NAME, answer.typedName())
                .set(CONFIRMATION_RECIPIENT.STATEMENT, answer.statement())
                .set(CONFIRMATION_RECIPIENT.IP_PREFIX, answer.ipPrefix())
                .set(CONFIRMATION_RECIPIENT.USER_AGENT, answer.userAgent())
                .set(CONFIRMATION_RECIPIENT.SIGNATURE, answer.signature())
                .set(CONFIRMATION_RECIPIENT.RESULT_DOCUMENT_ID, resultDocumentId)
                .where(CONFIRMATION_RECIPIENT.ID.eq(id),
                        CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()))
                .execute() == 1;
    }

    boolean decline(long id, String reason, Instant at, String ipPrefix, String userAgent) {
        return dsl.update(CONFIRMATION_RECIPIENT)
                .set(CONFIRMATION_RECIPIENT.STATUS, Status.DECLINED.name())
                .set(CONFIRMATION_RECIPIENT.ANSWERED_AT, utc(at))
                .set(CONFIRMATION_RECIPIENT.DECLINE_REASON, reason)
                .set(CONFIRMATION_RECIPIENT.IP_PREFIX, ipPrefix)
                .set(CONFIRMATION_RECIPIENT.USER_AGENT, userAgent)
                .where(CONFIRMATION_RECIPIENT.ID.eq(id),
                        CONFIRMATION_RECIPIENT.STATUS.in(Status.SENT.name(), Status.OPENED.name()))
                .execute() == 1;
    }

    /** The current tenants of the lease (role TENANT, valid today). */
    List<Party> tenants(long leaseId, LocalDate today) {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(today)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(today)))
                .orderBy(LEASE_PARTY.ID).fetch(r -> new Party(r.value1(), r.value2()));
    }

    /** All contacts of the lease (any role). */
    List<Long> partiesOfLease(long leaseId) {
        return dsl.selectDistinct(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId)).fetch(LEASE_PARTY.CONTACT_ID);
    }

    Optional<Long> propertyOfLease(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(LEASE.PROPERTY_ID);
    }

    Optional<String> leaseReference(long leaseId) {
        return dsl.select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(LEASE.REFERENCE);
    }

    /**
     * A lease contract needs the written form and is never confirmed by link (requirement 185, decision 628): a
     * document of a lease with category CONTRACT, or the generated or signed contract of the lease contract wizard.
     */
    boolean leaseContractDocument(long documentId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId), DOCUMENT.LEASE_ID.isNotNull(),
                DOCUMENT.CATEGORY.eq(DocumentCategory.CONTRACT.name()))
                || dsl.fetchExists(LEASE_CONTRACT, LEASE_CONTRACT.DOCUMENT_ID.eq(documentId)
                        .or(LEASE_CONTRACT.SIGNED_DOCUMENT_ID.eq(documentId)));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    Management management() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME), ORGANIZATION.REPLY_TO_EMAIL)
                .from(ORGANIZATION).where(ORGANIZATION.ID.eq(TenantContext.currentTenant().orElseThrow()))
                .fetchSingle(r -> new Management(r.value1(), r.value2()));
    }

    private org.jooq.SelectOnConditionStep<org.jooq.Record2<ConfirmationRecipientRecord, String>> recipientSelect() {
        return dsl.select(CONFIRMATION_RECIPIENT, CONTACT.DISPLAY_NAME).from(CONFIRMATION_RECIPIENT)
                .join(CONTACT).on(CONTACT.ID.eq(CONFIRMATION_RECIPIENT.CONTACT_ID));
    }

    private static Request request(ConfirmationRequestRecord r) {
        return new Request(r.getId(), ConfirmationKind.valueOf(r.getKind()), r.getDocumentId(), r.getDocumentHash(),
                r.getTitle(), r.getLeaseId(), r.getContactId(), r.getSubjectId(), r.getMessage(),
                r.getCreatedAt().toInstant(), instant(r.getWithdrawnAt()));
    }

    private static Recipient recipient(ConfirmationRecipientRecord r, String name) {
        return new Recipient(r.getId(), r.getRequestId(), r.getContactId(), name, r.getTokenSecret(),
                Status.valueOf(r.getStatus()), r.getSentAt().toInstant(), r.getEmailed(), instant(r.getOpenedAt()),
                instant(r.getRemindedAt()), instant(r.getAnsweredAt()), r.getTypedName(), r.getDeclineReason(),
                r.getResultDocumentId());
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
