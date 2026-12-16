package org.opentenancy.notifications;

import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.NOTIFICATION_PREFERENCE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/** Notifications and preferences of the current organization (row-level security). */
@Repository
class NotificationRepository {

    /** A notification as the bell lists it: ids and numbers only. */
    record Stored(long id, Long userId, NotificationKind kind, String recordTable, long recordId,
            Map<String, String> params, Instant createdAt, Instant readAt) {
    }

    /** The notifications of a user of the staff app. */
    static Condition ofUser(long userId) {
        return NOTIFICATION.USER_ID.eq(userId);
    }

    /** The notifications of a portal account (requirement 145). */
    static Condition ofPortalAccount(long portalAccountId) {
        return NOTIFICATION.PORTAL_ACCOUNT_ID.eq(portalAccountId);
    }

    private final DSLContext dsl;
    private final ObjectMapper json;

    NotificationRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    /** Writes one row per recipient; a daily occasion already written for the day is skipped. Returns the rows. */
    int insert(Collection<Long> userIds, NotificationKind kind, String recordTable, long recordId,
            Map<String, String> params, LocalDate occasionDate) {
        JSONB data = JSONB.valueOf(json.writeValueAsString(params));
        int written = 0;
        for (long userId : userIds) {
            var insert = dsl.insertInto(NOTIFICATION)
                    .set(NOTIFICATION.USER_ID, userId)
                    .set(NOTIFICATION.KIND, kind.name())
                    .set(NOTIFICATION.RECORD_TABLE, recordTable)
                    .set(NOTIFICATION.RECORD_ID, recordId)
                    .set(NOTIFICATION.PARAMS, data)
                    .set(NOTIFICATION.OCCASION_DATE, occasionDate);
            written += occasionDate == null ? insert.execute() : insert.onConflictDoNothing().execute();
        }
        return written;
    }

    /** Rows for portal accounts; no daily occasions there. */
    int insertPortal(Collection<Long> accountIds, NotificationKind kind, String recordTable, long recordId,
            Map<String, String> params) {
        JSONB data = JSONB.valueOf(json.writeValueAsString(params));
        int written = 0;
        for (long accountId : accountIds) {
            written += dsl.insertInto(NOTIFICATION)
                    .set(NOTIFICATION.PORTAL_ACCOUNT_ID, accountId)
                    .set(NOTIFICATION.KIND, kind.name())
                    .set(NOTIFICATION.RECORD_TABLE, recordTable)
                    .set(NOTIFICATION.RECORD_ID, recordId)
                    .set(NOTIFICATION.PARAMS, data)
                    .execute();
        }
        return written;
    }

    PageResponse<Stored> page(Condition owner, boolean unreadOnly, NotificationKind kind, PageQuery query) {
        Condition condition = owner;
        if (unreadOnly) {
            condition = condition.and(NOTIFICATION.READ_AT.isNull());
        }
        if (kind != null) {
            condition = condition.and(NOTIFICATION.KIND.eq(kind.name()));
        }
        List<Stored> items = dsl.selectFrom(NOTIFICATION).where(condition)
                .orderBy(NOTIFICATION.CREATED_AT.desc(), NOTIFICATION.ID.desc())
                .limit(query.size()).offset(query.offset())
                .fetch(this::toStored);
        return PageResponse.of(items, query, dsl.fetchCount(NOTIFICATION, condition));
    }

    int unread(Condition owner) {
        return dsl.fetchCount(NOTIFICATION, owner, NOTIFICATION.READ_AT.isNull());
    }

    /** False if the notification is not the owner's. */
    boolean markRead(Condition owner, long id, Instant now) {
        int found = dsl.fetchCount(NOTIFICATION, NOTIFICATION.ID.eq(id), owner);
        dsl.update(NOTIFICATION).set(NOTIFICATION.READ_AT, now.atOffset(ZoneOffset.UTC))
                .where(NOTIFICATION.ID.eq(id), owner, NOTIFICATION.READ_AT.isNull())
                .execute();
        return found == 1;
    }

    int markAllRead(Condition owner, Instant now) {
        return dsl.update(NOTIFICATION).set(NOTIFICATION.READ_AT, now.atOffset(ZoneOffset.UTC))
                .where(owner, NOTIFICATION.READ_AT.isNull())
                .execute();
    }

    /** Unread notifications of staff not emailed yet, created after {@code since}, oldest first. */
    List<Stored> pendingEmail(Instant since) {
        return dsl.selectFrom(NOTIFICATION)
                .where(NOTIFICATION.USER_ID.isNotNull(), NOTIFICATION.EMAILED_AT.isNull(), NOTIFICATION.READ_AT.isNull(),
                        NOTIFICATION.CREATED_AT.gt(since.atOffset(ZoneOffset.UTC)))
                .orderBy(NOTIFICATION.CREATED_AT, NOTIFICATION.ID)
                .fetch(this::toStored);
    }

    void markEmailed(Collection<Long> ids, Instant now) {
        dsl.update(NOTIFICATION).set(NOTIFICATION.EMAILED_AT, now.atOffset(ZoneOffset.UTC))
                .where(NOTIFICATION.ID.in(ids)).execute();
    }

    /** Deletion concept: read notifications after 90 days, unread after 180. */
    int deleteOld(Instant now) {
        OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
        return dsl.deleteFrom(NOTIFICATION)
                .where(NOTIFICATION.READ_AT.isNotNull().and(NOTIFICATION.CREATED_AT.lt(at.minusDays(90)))
                        .or(NOTIFICATION.CREATED_AT.lt(at.minusDays(180))))
                .execute();
    }

    /** The organization's defaults ({@code userId} null) or a user's own choices. */
    Map<NotificationKind, Delivery> preferences(Long userId) {
        Map<NotificationKind, Delivery> preferences = new EnumMap<>(NotificationKind.class);
        dsl.selectFrom(NOTIFICATION_PREFERENCE)
                .where(userId == null ? NOTIFICATION_PREFERENCE.USER_ID.isNull()
                        : NOTIFICATION_PREFERENCE.USER_ID.eq(userId))
                .forEach(r -> preferences.put(NotificationKind.valueOf(r.getKind()),
                        Delivery.valueOf(r.getDelivery())));
        return preferences;
    }

    /** Replaces the choices: kinds missing from the map fall back (user → organization → built-in). */
    void savePreferences(Long userId, Map<NotificationKind, Delivery> preferences) {
        dsl.deleteFrom(NOTIFICATION_PREFERENCE)
                .where(userId == null ? NOTIFICATION_PREFERENCE.USER_ID.isNull()
                        : NOTIFICATION_PREFERENCE.USER_ID.eq(userId))
                .execute();
        preferences.forEach((kind, delivery) -> dsl.insertInto(NOTIFICATION_PREFERENCE)
                .set(NOTIFICATION_PREFERENCE.USER_ID, userId)
                .set(NOTIFICATION_PREFERENCE.KIND, kind.name())
                .set(NOTIFICATION_PREFERENCE.DELIVERY, delivery.name())
                .execute());
    }

    /** Organizations with notifications waiting for an email (jobs run per organization). */
    List<Long> organizationIds() {
        return dsl.select(ORGANIZATION.ID).from(ORGANIZATION).orderBy(ORGANIZATION.ID).fetch(ORGANIZATION.ID);
    }

    private Stored toStored(Record r) {
        Map<String, String> params = new LinkedHashMap<>();
        json.readTree(r.get(NOTIFICATION.PARAMS).data()).properties()
                .forEach(e -> params.put(e.getKey(), e.getValue().asString()));
        return new Stored(r.get(NOTIFICATION.ID), r.get(NOTIFICATION.USER_ID),
                NotificationKind.valueOf(r.get(NOTIFICATION.KIND)), r.get(NOTIFICATION.RECORD_TABLE),
                r.get(NOTIFICATION.RECORD_ID), params,
                r.get(NOTIFICATION.CREATED_AT).toInstant(),
                r.get(NOTIFICATION.READ_AT) == null ? null : r.get(NOTIFICATION.READ_AT).toInstant());
    }
}
