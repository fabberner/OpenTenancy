package org.opentenancy.tickets;

import java.util.List;
import java.util.Map;

import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.tickets.TicketRepository.TicketView;
import org.springframework.stereotype.Component;

/**
 * The notifications of tickets (requirement 144, decisions 380 and 381): a new damage report from the portal goes to
 * the responsible user of the property, else to everyone who works on tasks; a reply to the assignee of the ticket,
 * else the same. The author is never notified (the service skips the acting user).
 */
@Component
class TicketNotifications {

    private final NotificationService notifications;

    TicketNotifications(NotificationService notifications) {
        this.notifications = notifications;
    }

    void reported(TicketView ticket) {
        notifications.notify(NotificationKind.TICKET_NEW, ticket.id(), params(ticket),
                notifications.responsibleOr(ticket.propertyId(), Permission.TASK_WRITE));
    }

    void replied(TicketView ticket) {
        List<Long> recipients = ticket.assigneeId() != null ? List.of(ticket.assigneeId())
                : notifications.responsibleOr(ticket.propertyId(), Permission.TASK_WRITE);
        notifications.notify(NotificationKind.TICKET_REPLY, ticket.id(), params(ticket), recipients);
    }

    private static Map<String, String> params(TicketView ticket) {
        return Map.of("number", "T-%06d".formatted(ticket.number()));
    }
}
