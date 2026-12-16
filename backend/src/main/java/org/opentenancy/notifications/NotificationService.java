package org.opentenancy.notifications;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.opentenancy.jooq.Tables.PROPERTY;

/**
 * Writes notifications in the caller's transaction (ADR-047) and serves the bell and the preferences (requirement
 * 143). Recipients must be active and have the permission of the kind; the acting user is never notified of their own
 * action (requirement 144). Parameters are ids and numbers only (decision 383).
 */
@Service
public class NotificationService {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final StaffDirectory staff;
    private final DSLContext dsl;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, StaffDirectory staff, DSLContext dsl, Clock clock) {
        this.notifications = notifications;
        this.staff = staff;
        this.dsl = dsl;
        this.clock = clock;
    }

    /** Notifies the users of an event; returns how many were notified. */
    @Transactional
    public int notify(NotificationKind kind, long recordId, Map<String, String> params, Collection<Long> recipients) {
        return write(kind, kind.recordTable(), recordId, params, recipients, null);
    }

    /** The same for a record of another table than the kind's own. */
    @Transactional
    public int notify(NotificationKind kind, String recordTable, long recordId, Map<String, String> params,
            Collection<Long> recipients) {
        return write(kind, recordTable, recordId, params, recipients, null);
    }

    /** A daily occasion: once per recipient, record and day, however often the job runs. */
    @Transactional
    public int notifyOnce(NotificationKind kind, long recordId, Map<String, String> params,
            Collection<Long> recipients, LocalDate day) {
        return write(kind, kind.recordTable(), recordId, params, recipients, day);
    }

    /**
     * The recipients of an occasion at a property (decision 381): its responsible user, or – none set – every active
     * user with the permission.
     */
    @Transactional(readOnly = true)
    public List<Long> responsibleOr(Long propertyId, Permission permission) {
        if (propertyId != null) {
            Long responsible = dsl.select(PROPERTY.RESPONSIBLE_USER_ID).from(PROPERTY)
                    .where(PROPERTY.ID.eq(propertyId)).fetchOne(PROPERTY.RESPONSIBLE_USER_ID);
            if (responsible != null && staff.active(responsible).isPresent()) {
                return List.of(responsible);
            }
        }
        return staff.activeWith(permission);
    }

    private int write(NotificationKind kind, String recordTable, long recordId, Map<String, String> params,
            Collection<Long> recipients, LocalDate day) {
        OptionalLong actor = TenantContext.currentUser();
        Set<Long> allowed = new LinkedHashSet<>();
        for (long userId : new LinkedHashSet<>(recipients)) {
            if (actor.isPresent() && actor.getAsLong() == userId) {
                continue;
            }
            staff.active(userId).filter(member -> member.has(kind.permission())).ifPresent(m -> allowed.add(userId));
        }
        if (allowed.isEmpty()) {
            LOG.warn("No recipient for notification {} of {} {}", kind, recordTable, recordId);
            return 0;
        }
        return notifications.insert(allowed, kind, recordTable, recordId, params, day);
    }

    /**
     * A notification for portal accounts (requirement 145): shown by the portal bell; the caller decides about the
     * email. The record is named by its table, e.g. ticket or portal_request for replies.
     */
    @Transactional
    public int notifyPortal(NotificationKind kind, String recordTable, long recordId, Map<String, String> params,
            Collection<Long> portalAccountIds) {
        return notifications.insertPortal(new LinkedHashSet<>(portalAccountIds), kind, recordTable, recordId, params);
    }

    @Transactional(readOnly = true)
    PageResponse<NotificationRepository.Stored> page(Condition owner, boolean unreadOnly, NotificationKind kind,
            PageQuery query) {
        return notifications.page(owner, unreadOnly, kind, query);
    }

    @Transactional(readOnly = true)
    int unread(Condition owner) {
        return notifications.unread(owner);
    }

    @Transactional
    void markRead(Condition owner, long id) {
        if (!notifications.markRead(owner, id, clock.instant())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @Transactional
    int markAllRead(Condition owner) {
        return notifications.markAllRead(owner, clock.instant());
    }

    /** What the user gets per kind: their choice, else the organization's default, else the kind's default. */
    @Transactional(readOnly = true)
    Map<NotificationKind, Delivery> effective(long userId) {
        Map<NotificationKind, Delivery> defaults = notifications.preferences(null);
        Map<NotificationKind, Delivery> own = notifications.preferences(userId);
        Map<NotificationKind, Delivery> result = new EnumMap<>(NotificationKind.class);
        for (NotificationKind kind : NotificationKind.values()) {
            if (kind.staff()) {
                result.put(kind, own.getOrDefault(kind, defaults.getOrDefault(kind, kind.defaultDelivery())));
            }
        }
        return result;
    }

    /** The organization's defaults, filled up with the built-in ones. */
    @Transactional(readOnly = true)
    Map<NotificationKind, Delivery> organizationDefaults() {
        Map<NotificationKind, Delivery> defaults = notifications.preferences(null);
        Map<NotificationKind, Delivery> result = new EnumMap<>(NotificationKind.class);
        for (NotificationKind kind : NotificationKind.values()) {
            if (kind.staff()) {
                result.put(kind, defaults.getOrDefault(kind, kind.defaultDelivery()));
            }
        }
        return result;
    }

    @Transactional
    void saveOwn(long userId, Map<NotificationKind, Delivery> preferences) {
        notifications.savePreferences(userId, preferences);
    }

    @Transactional
    void saveDefaults(Map<NotificationKind, Delivery> preferences) {
        notifications.savePreferences(null, preferences);
    }
}
