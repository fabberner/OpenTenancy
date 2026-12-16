package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST_MESSAGE;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestType;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Requests from the portal and their messages (requirement 059). */
@Repository
class PortalRequestRepository {

    private static final SortOptions SORT = SortOptions.of(Map.of("submittedAt", PORTAL_REQUEST.SUBMITTED_AT,
            "status", PORTAL_REQUEST.STATUS, "type", PORTAL_REQUEST.TYPE), "submittedAt", PORTAL_REQUEST.ID);
    private static final char LIKE_ESCAPE = '\\';

    private final DSLContext dsl;
    private final ObjectMapper json;

    PortalRequestRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    /** A stored request with the names of its requester and object. The payload holds personal data. */
    record StoredRequest(long id, RequestType type, RequestStatus status, long contactId, String contactName,
            Long portalAccountId, RequestObject object, String propertyName, String unitName, String leaseReference,
            JsonNode payload, Instant submittedAt, String decidedBy, Instant decidedAt, String answer,
            String resultType, Long resultId, int version) {

        @Override
        public String toString() {
            return "StoredRequest[id=" + id + ", type=" + type + ", status=" + status + ", redacted]";
        }
    }

    /** A message; internal notes are for staff only. */
    record Message(long id, String text, boolean internal, boolean question, boolean fromRequester,
            String authorName, Instant createdAt, Long authorUserId) {

        @Override
        public String toString() {
            return "Message[id=" + id + ", redacted]";
        }
    }

    /** Filters of the staff list. */
    record Filter(Boolean open, RequestStatus status, RequestType type, Long propertyId, Long leaseId,
            Long contactId) {
    }

    long insert(RequestType type, long contactId, long portalAccountId, RequestObject object, JsonNode payload,
            Instant submittedAt) {
        return dsl.insertInto(PORTAL_REQUEST)
                .set(PORTAL_REQUEST.TYPE, type.name())
                .set(PORTAL_REQUEST.STATUS, RequestStatus.SUBMITTED.name())
                .set(PORTAL_REQUEST.CONTACT_ID, contactId)
                .set(PORTAL_REQUEST.PORTAL_ACCOUNT_ID, portalAccountId)
                .set(PORTAL_REQUEST.PROPERTY_ID, object.propertyId())
                .set(PORTAL_REQUEST.UNIT_ID, object.unitId())
                .set(PORTAL_REQUEST.LEASE_ID, object.leaseId())
                .set(PORTAL_REQUEST.PAYLOAD, jsonb(payload))
                .set(PORTAL_REQUEST.SUBMITTED_AT, utc(submittedAt))
                .returning(PORTAL_REQUEST.ID).fetchSingle(PORTAL_REQUEST.ID);
    }

    Optional<StoredRequest> find(long id) {
        return select().where(PORTAL_REQUEST.ID.eq(id)).fetchOptional(this::toRequest);
    }

    PageResponse<StoredRequest> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.open() != null) {
            Condition open = PORTAL_REQUEST.STATUS.in(openStatuses());
            conditions.add(filter.open() ? open : DSL.not(open));
        }
        if (filter.status() != null) {
            conditions.add(PORTAL_REQUEST.STATUS.eq(filter.status().name()));
        }
        if (filter.type() != null) {
            conditions.add(PORTAL_REQUEST.TYPE.eq(filter.type().name()));
        }
        if (filter.propertyId() != null) {
            conditions.add(PORTAL_REQUEST.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.leaseId() != null) {
            conditions.add(PORTAL_REQUEST.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.contactId() != null) {
            conditions.add(PORTAL_REQUEST.CONTACT_ID.eq(filter.contactId()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE), LEASE.REFERENCE.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        List<StoredRequest> items = select().where(conditions).orderBy(SORT.orderBy(query.sort() == null ? "submittedAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(this::toRequest);
        int total = dsl.fetchCount(select().where(conditions));
        return PageResponse.of(items, query, total);
    }

    /** The requests a portal user sees: their own and the shared types of their leases, newest first. */
    List<StoredRequest> forPortal(long contactId, Collection<Long> leaseIds) {
        List<String> shared = java.util.Arrays.stream(RequestType.values()).filter(RequestType::sharedWithCoTenants)
                .map(Enum::name).toList();
        return select().where(PORTAL_REQUEST.CONTACT_ID.eq(contactId)
                        .or(PORTAL_REQUEST.LEASE_ID.in(leaseIds).and(PORTAL_REQUEST.TYPE.in(shared))))
                .orderBy(PORTAL_REQUEST.SUBMITTED_AT.desc(), PORTAL_REQUEST.ID.desc()).fetch(this::toRequest);
    }

    int countOpen() {
        return dsl.fetchCount(PORTAL_REQUEST, PORTAL_REQUEST.STATUS.in(openStatuses()));
    }

    int countSince(long contactId, Instant since) {
        return dsl.fetchCount(PORTAL_REQUEST, PORTAL_REQUEST.CONTACT_ID.eq(contactId),
                PORTAL_REQUEST.SUBMITTED_AT.ge(utc(since)));
    }

    boolean openOfType(RequestType type, long leaseId) {
        return dsl.fetchExists(PORTAL_REQUEST, PORTAL_REQUEST.TYPE.eq(type.name()),
                PORTAL_REQUEST.LEASE_ID.eq(leaseId), PORTAL_REQUEST.STATUS.in(openStatuses()));
    }

    /** Replaces the data, e.g. to add the photos stored after the request (requirement 060). */
    void updatePayload(long id, JsonNode payload) {
        dsl.update(PORTAL_REQUEST).set(PORTAL_REQUEST.PAYLOAD, jsonb(payload)).where(PORTAL_REQUEST.ID.eq(id))
                .execute();
    }

    /** Changes the status if the version matches. */
    boolean setStatus(long id, int version, RequestStatus status) {
        return dsl.update(PORTAL_REQUEST).set(PORTAL_REQUEST.STATUS, status.name())
                .where(PORTAL_REQUEST.ID.eq(id), PORTAL_REQUEST.VERSION.eq(version)).execute() == 1;
    }

    boolean decide(long id, int version, RequestStatus status, long userId, Instant at, String answer,
            String resultType, Long resultId) {
        return dsl.update(PORTAL_REQUEST)
                .set(PORTAL_REQUEST.STATUS, status.name())
                .set(PORTAL_REQUEST.DECIDED_BY, userId)
                .set(PORTAL_REQUEST.DECIDED_AT, utc(at))
                .set(PORTAL_REQUEST.ANSWER, answer)
                .set(PORTAL_REQUEST.RESULT_TYPE, resultType)
                .set(PORTAL_REQUEST.RESULT_ID, resultId)
                .where(PORTAL_REQUEST.ID.eq(id), PORTAL_REQUEST.VERSION.eq(version)).execute() == 1;
    }

    void insertMessage(long requestId, String text, boolean internal, boolean question, Long portalAccountId) {
        dsl.insertInto(PORTAL_REQUEST_MESSAGE)
                .set(PORTAL_REQUEST_MESSAGE.REQUEST_ID, requestId)
                .set(PORTAL_REQUEST_MESSAGE.TEXT, text)
                .set(PORTAL_REQUEST_MESSAGE.INTERNAL, internal)
                .set(PORTAL_REQUEST_MESSAGE.QUESTION, question)
                .set(PORTAL_REQUEST_MESSAGE.PORTAL_ACCOUNT_ID, portalAccountId)
                .execute();
    }

    /** Messages of the request, oldest first; without internal notes unless {@code withInternal}. */
    List<Message> messages(long requestId, boolean withInternal, String requesterName) {
        Condition visible = withInternal ? DSL.noCondition() : PORTAL_REQUEST_MESSAGE.INTERNAL.isFalse();
        return dsl.select(PORTAL_REQUEST_MESSAGE.ID, PORTAL_REQUEST_MESSAGE.TEXT, PORTAL_REQUEST_MESSAGE.INTERNAL,
                        PORTAL_REQUEST_MESSAGE.QUESTION, PORTAL_REQUEST_MESSAGE.PORTAL_ACCOUNT_ID,
                        APP_USER.DISPLAY_NAME, PORTAL_REQUEST_MESSAGE.CREATED_AT, APP_USER.ID)
                .from(PORTAL_REQUEST_MESSAGE)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(PORTAL_REQUEST_MESSAGE.CREATED_BY))
                .where(PORTAL_REQUEST_MESSAGE.REQUEST_ID.eq(requestId), visible)
                .orderBy(PORTAL_REQUEST_MESSAGE.CREATED_AT, PORTAL_REQUEST_MESSAGE.ID)
                .fetch(r -> {
                    boolean fromRequester = r.value5() != null;
                    return new Message(r.value1(), r.value2(), r.value3(), r.value4(), fromRequester,
                            fromRequester ? requesterName : r.value6(), r.value7().toInstant(),
                            fromRequester ? null : r.value8());
                });
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(PORTAL_REQUEST.fields())
                .select(CONTACT.DISPLAY_NAME, PROPERTY.NAME, UNIT.NAME, LEASE.REFERENCE, APP_USER.DISPLAY_NAME)
                .from(PORTAL_REQUEST)
                .join(CONTACT).on(CONTACT.ID.eq(PORTAL_REQUEST.CONTACT_ID))
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(PORTAL_REQUEST.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(PORTAL_REQUEST.UNIT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(PORTAL_REQUEST.LEASE_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(PORTAL_REQUEST.DECIDED_BY));
    }

    private StoredRequest toRequest(Record r) {
        OffsetDateTime decided = r.get(PORTAL_REQUEST.DECIDED_AT);
        return new StoredRequest(r.get(PORTAL_REQUEST.ID), RequestType.valueOf(r.get(PORTAL_REQUEST.TYPE)),
                RequestStatus.valueOf(r.get(PORTAL_REQUEST.STATUS)), r.get(PORTAL_REQUEST.CONTACT_ID),
                r.get(CONTACT.DISPLAY_NAME), r.get(PORTAL_REQUEST.PORTAL_ACCOUNT_ID),
                new RequestObject(r.get(PORTAL_REQUEST.PROPERTY_ID), r.get(PORTAL_REQUEST.UNIT_ID),
                        r.get(PORTAL_REQUEST.LEASE_ID)),
                r.get(PROPERTY.NAME), r.get(UNIT.NAME), r.get(LEASE.REFERENCE),
                json.readTree(r.get(PORTAL_REQUEST.PAYLOAD).data()), r.get(PORTAL_REQUEST.SUBMITTED_AT).toInstant(),
                r.get(APP_USER.DISPLAY_NAME), decided == null ? null : decided.toInstant(),
                r.get(PORTAL_REQUEST.ANSWER), r.get(PORTAL_REQUEST.RESULT_TYPE), r.get(PORTAL_REQUEST.RESULT_ID),
                r.get(PORTAL_REQUEST.VERSION));
    }

    private JSONB jsonb(JsonNode node) {
        return JSONB.valueOf(json.writeValueAsString(node));
    }

    private static List<String> openStatuses() {
        return java.util.Arrays.stream(RequestStatus.values()).filter(RequestStatus::open).map(Enum::name).toList();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
