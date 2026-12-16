package org.opentenancy.tickets;


import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tickets.TicketRepository.EventView;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.opentenancy.tickets.TicketRepository.TicketView;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Damage reports in the portal (requirement 027, decision 93): the reporter sees their tickets with title, place,
 * status and dates, the status changes and the comments marked "visible to reporter"; assignee, contractor, cost
 * limit, bills and internal notes are never shown. Requires the tenant to be bound.
 */
@Component
public class PortalTickets {

    /** Damage reports per contact and day (requirement 027). */
    public static final int MAX_REPORTS_PER_DAY = 10;

    private final TicketRepository tickets;
    private final Clock clock;
    private final TicketNotifications notifications;

    PortalTickets(TicketRepository tickets, Clock clock, TicketNotifications notifications) {
        this.notifications = notifications;
        this.tickets = tickets;
        this.clock = clock;
    }

    /** A ticket as the reporter sees it. */
    public record PortalTicket(long id, String reference, String propertyName, String buildingName, String unitName,
            String title, String description, boolean urgent, TicketStatus status, LocalDate reportedAt,
            Instant doneAt, TicketSource source) {

        @Override
        public String toString() {
            return "PortalTicket[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** A visible entry of the history; {@code own}: written by the reporter. */
    public record PortalTicketEvent(long id, TicketEventType type, String text, String oldStatus, String newStatus,
            Instant createdAt, boolean own) {

        @Override
        public String toString() {
            return "PortalTicketEvent[id=" + id + ", type=" + type + ", redacted]";
        }
    }

    /** What the reporter enters; the place was checked against the reporter's leases by the caller. */
    public record DamageReport(long propertyId, Long buildingId, Long unitId, String title, String description,
            boolean urgent, boolean contactConsent) {

        @Override
        public String toString() {
            return "DamageReport[propertyId=" + propertyId + ", redacted]";
        }
    }

    @Transactional(readOnly = true)
    public List<PortalTicket> reportedBy(long contactId) {
        return tickets.reportedBy(contactId).stream().map(PortalTickets::toPortal).toList();
    }

    @Transactional(readOnly = true)
    public Set<Long> idsReportedBy(long contactId) {
        return Set.copyOf(tickets.idsReportedBy(contactId));
    }

    /** Tickets of a unit for its owners: the caller checked the ownership (requirement 058, decision 167). */
    @Transactional(readOnly = true)
    public List<PortalTicket> ofUnit(long unitId) {
        return tickets.ofUnit(unitId, 20).stream().map(PortalTickets::toPortal).toList();
    }

    /** The ticket if the contact reported it. */
    @Transactional(readOnly = true)
    public Optional<PortalTicket> find(long id, long contactId) {
        return tickets.find(id).filter(t -> Long.valueOf(contactId).equals(t.reportedByContactId()))
                .map(PortalTickets::toPortal);
    }

    /**
     * The history the reporter sees: creation, status changes (without the internal note unless it was marked
     * visible) and visible comments; oldest first.
     */
    @Transactional(readOnly = true)
    public List<PortalTicketEvent> events(long id) {
        return tickets.events(id).stream()
                .filter(PortalTickets::visible)
                .map(e -> new PortalTicketEvent(e.id(), e.type(), e.visibleToReporter() ? e.text() : null,
                        e.type() == TicketEventType.STATUS ? e.oldValue() : null,
                        e.type() == TicketEventType.STATUS ? e.newValue() : null, e.createdAt(), e.fromPortal()))
                .toList()
                .reversed();
    }

    /** Creates the ticket with source PORTAL and status NEW (decision 93), at most ten per contact and day. */
    @Transactional
    public PortalTicket report(long contactId, DamageReport report) {
        Instant now = clock.instant();
        if (tickets.countPortalReportsSince(contactId, now.minus(Duration.ofDays(1))) >= MAX_REPORTS_PER_DAY) {
            throw new ConflictException(ProblemCodes.PORTAL_LIMIT, "At most 10 damage reports per day.");
        }
        if (tickets.propertyArchived(report.propertyId()).orElse(true)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
        TicketData data = new TicketData(report.propertyId(), report.buildingId(), report.unitId(), null,
                report.title(), report.description(),
                report.urgent() ? TicketPriority.URGENT : TicketPriority.NORMAL, contactId, LocalDate.now(clock),
                null, null, null);
        long id = tickets.insert(data, TicketSource.PORTAL);
        if (report.contactConsent()) {
            tickets.setContactConsent(id);
        }
        tickets.addEvent(id, TicketEventType.CREATED, null, null, null, null, true, null);
        TicketView view = tickets.find(id).orElseThrow();
        notifications.reported(view);
        return toPortal(view);
    }

    /** A comment of the reporter, visible to staff and the reporter; only while the ticket is open. */
    @Transactional
    public void comment(long id, String text, long portalAccountId) {
        requireOpen(id);
        tickets.addEvent(id, TicketEventType.COMMENT, text, null, null, null, true, portalAccountId);
        notifications.replied(tickets.find(id).orElseThrow());
    }

    /**
     * The reporter objects to the contractor's "done" (decision 530): only while the ticket waits; it is back in
     * progress and staff are notified.
     */
    @Transactional
    public void notDone(long id, String note, long portalAccountId) {
        TicketView ticket = tickets.find(id).orElseThrow();
        if (ticket.status() != TicketStatus.WAITING) {
            throw new ConflictException(ProblemCodes.TICKET_STATUS_TRANSITION, "The ticket does not wait.");
        }
        tickets.setStatus(id, ticket.version(), TicketStatus.IN_PROGRESS, null);
        tickets.addEvent(id, TicketEventType.NOT_DONE, note, null, null, null, true, portalAccountId);
        tickets.addEvent(id, TicketEventType.STATUS, null, TicketStatus.WAITING.name(),
                TicketStatus.IN_PROGRESS.name(), null, true, portalAccountId);
        notifications.replied(tickets.find(id).orElseThrow());
    }

    /** Throws if the ticket is done or cancelled: photos and comments are added only to open tickets. */
    @Transactional(readOnly = true)
    public void requireOpen(long id) {
        TicketView ticket = tickets.find(id).orElseThrow();
        if (ticket.status().isClosed() || ticket.propertyArchived()) {
            throw new ConflictException(ProblemCodes.TICKET_CLOSED, "The damage report is closed.");
        }
    }

    private static boolean visible(EventView e) {
        return switch (e.type()) {
            case CREATED, STATUS -> true;
            case COMMENT, CONTRACTOR_DONE, CONTRACTOR_DATE, NOT_DONE -> e.visibleToReporter();
            default -> false;
        };
    }

    private static PortalTicket toPortal(TicketView t) {
        return new PortalTicket(t.id(), t.reference(), t.propertyName(), t.buildingName(), t.unitName(), t.title(),
                t.description(), t.priority() == TicketPriority.URGENT, t.status(), t.reportedAt(), t.doneAt(),
                t.source());
    }
}
