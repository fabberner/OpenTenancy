package org.opentenancy.notifications;

import java.util.Map;

import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.jobs.OperatingProblemStarted;
import org.opentenancy.shared.security.Permission;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Tells the administrators about a new technical problem, once until it is solved (requirement 208). */
@Component
class OperatingProblemListener {

    private final NotificationService notifications;
    private final StaffDirectory staff;

    OperatingProblemListener(NotificationService notifications, StaffDirectory staff) {
        this.notifications = notifications;
        this.staff = staff;
    }

    @EventListener
    void onStarted(OperatingProblemStarted event) {
        notifications.notify(NotificationKind.OPERATING_PROBLEM, event.id(), Map.of("problem", event.problem().name()),
                staff.activeWith(Permission.ORGANIZATION_ADMIN));
    }
}
