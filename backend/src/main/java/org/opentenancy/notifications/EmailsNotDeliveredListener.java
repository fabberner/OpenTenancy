package org.opentenancy.notifications;

import static org.opentenancy.jooq.Tables.LEASE;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.communication.EmailSource;
import org.opentenancy.communication.EmailsNotDelivered;
import org.opentenancy.communication.EmailsNotDelivered.Email;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.security.Permission;
import org.jooq.DSLContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells who sent an email that it was not delivered (requirement 209, decision 591): one notification per run of the
 * email job, however many emails failed. Emails of jobs go to the responsible user of the lease's property.
 */
@Component
class EmailsNotDeliveredListener {

    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final DSLContext dsl;

    EmailsNotDeliveredListener(NotificationService notifications, StaffDirectory staff, DSLContext dsl) {
        this.notifications = notifications;
        this.staff = staff;
        this.dsl = dsl;
    }

    @EventListener
    @Transactional
    public void onNotDelivered(EmailsNotDelivered event) {
        Map<Long, List<Email>> byRecipient = new LinkedHashMap<>();
        for (Email email : event.emails()) {
            if (email.source() == EmailSource.INVITATION) {
                notifications.notify(NotificationKind.INVITATION_FAILED, email.sourceId(), Map.of(),
                        staff.activeWith(Permission.USER_ADMIN));
            } else {
                recipients(email).forEach(user -> byRecipient.computeIfAbsent(user, u -> new ArrayList<>()).add(email));
            }
        }
        byRecipient.forEach((user, emails) -> notifications.notify(NotificationKind.EMAIL_FAILED,
                emails.getFirst().id(), Map.of("count", String.valueOf(emails.size())), List.of(user)));
    }

    private List<Long> recipients(Email email) {
        if (email.sentBy() != null && staff.active(email.sentBy()).isPresent()) {
            return List.of(email.sentBy());
        }
        Long propertyId = email.leaseId() == null ? null : dsl.select(LEASE.PROPERTY_ID).from(LEASE)
                .where(LEASE.ID.eq(email.leaseId())).fetchOne(LEASE.PROPERTY_ID);
        return notifications.responsibleOr(propertyId, Permission.LETTER_WRITE);
    }
}
