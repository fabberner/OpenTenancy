package org.opentenancy.portal;

import java.util.Map;

import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.security.Permission;
import org.springframework.stereotype.Component;

/**
 * Staff notifications of portal requests (requirement 144, decisions 380 and 381): a new request and every reply go to
 * the responsible user of the property, else to everyone who decides requests; the author is never notified.
 */
@Component
class RequestNotifications {

    private final NotificationService notifications;

    RequestNotifications(NotificationService notifications) {
        this.notifications = notifications;
    }

    void submitted(long requestId, Long propertyId) {
        notify(NotificationKind.REQUEST_NEW, requestId, propertyId);
    }

    void replied(long requestId, Long propertyId) {
        notify(NotificationKind.REQUEST_REPLY, requestId, propertyId);
    }

    private void notify(NotificationKind kind, long requestId, Long propertyId) {
        notifications.notify(kind, requestId, Map.of("number", "#" + requestId),
                notifications.responsibleOr(propertyId, Permission.REQUEST_DECIDE));
    }
}
