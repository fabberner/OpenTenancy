package org.opentenancy.tickets;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.opentenancy.accounting.TicketBillLinked;
import org.opentenancy.communication.TicketLetterWritten;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tickets.TicketRepository.ComponentPlace;
import org.opentenancy.tickets.TicketRepository.EventView;
import org.opentenancy.tickets.TicketRepository.Filter;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.opentenancy.tickets.TicketRepository.TicketView;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Damage reports with status, history and contractor order (requirement 018, decisions 56–58). Every change is
 * recorded in the history; tickets of archived properties and closed tickets are read-only.
 */
@Service
@Transactional
class TicketService {

    private final TicketRepository tickets;
    private final ApplicationEventPublisher events;
    private final TicketNotifications notifications;
    private final Clock clock;

    TicketService(TicketRepository tickets, ApplicationEventPublisher events, Clock clock,
            TicketNotifications notifications) {
        this.notifications = notifications;
        this.tickets = tickets;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    PageResponse<TicketView> list(Filter filter, PageQuery query) {
        return tickets.list(filter, query);
    }

    @Transactional(readOnly = true)
    TicketView get(long id) {
        return tickets.find(id).orElseThrow(TicketService::notFound);
    }

    @Transactional(readOnly = true)
    List<EventView> events(long id) {
        get(id);
        return tickets.events(id);
    }

    TicketView create(TicketData data) {
        return create(data, null);
    }

    /** Creates the ticket; a stored document it was made from is linked to it (requirement 170). */
    TicketView create(TicketData data, Long documentId) {
        TicketData valid = validated(data);
        if (documentId != null && !tickets.documentExists(documentId)) {
            throw new FieldValidationException("documentId", "NotFound");
        }
        long id = tickets.insert(valid);
        if (documentId != null) {
            tickets.linkDocument(id, documentId);
        }
        tickets.addEvent(id, TicketEventType.CREATED, null, null, null, null);
        if (valid.assigneeId() != null) {
            tickets.addEvent(id, TicketEventType.ASSIGNED, null, null, userName(valid.assigneeId()), null);
        }
        if (valid.vendorContactId() != null) {
            tickets.addEvent(id, TicketEventType.VENDOR, null, null, contactName(valid.vendorContactId()), null);
        }
        // A new ticket completes a "create ticket" step of a process on its property (requirement 062).
        events.publishEvent(new ProcessSignal("CREATE_TICKET", null, valid.propertyId(), valid.unitId(), null, null,
                "TICKET", id));
        return get(id);
    }

    /** Changes the data; a new assignee or contractor is recorded in the history. */
    TicketView update(long id, int version, TicketData data) {
        TicketView ticket = requireChangeable(id);
        if (data.propertyId() != ticket.propertyId()) {
            requireChangeableProperty(data.propertyId());
        }
        TicketData valid = validated(data);
        if (!tickets.update(id, version, valid)) {
            throw new ConcurrentModificationException();
        }
        if (!Objects.equals(ticket.assigneeId(), valid.assigneeId())) {
            tickets.addEvent(id, TicketEventType.ASSIGNED, null, ticket.assigneeName(),
                    valid.assigneeId() == null ? null : userName(valid.assigneeId()), null);
        }
        if (!Objects.equals(ticket.vendorContactId(), valid.vendorContactId())) {
            tickets.addEvent(id, TicketEventType.VENDOR, null, ticket.vendorName(),
                    valid.vendorContactId() == null ? null : contactName(valid.vendorContactId()), null);
        }
        return get(id);
    }

    /** Changes the status along the allowed transitions (decision 56), with an optional note. */
    TicketView changeStatus(long id, int version, TicketStatus status, String note) {
        TicketView ticket = get(id);
        requireChangeableProperty(ticket.propertyId());
        if (!ticket.status().canChangeTo(status)) {
            throw new ConflictException(ProblemCodes.TICKET_STATUS_TRANSITION,
                    "The ticket cannot change from " + ticket.status() + " to " + status + ".");
        }
        if (!tickets.setStatus(id, version, status, status == TicketStatus.DONE ? clock.instant() : null)) {
            throw new ConcurrentModificationException();
        }
        tickets.addEvent(id, TicketEventType.STATUS, note, ticket.status().name(), status.name(), null);
        events.publishEvent(new TicketStatusChanged(id, ticket.reportedByContactId(), status));
        if (status == TicketStatus.DONE) {
            events.publishEvent(ProcessSignal.ticket("TICKET_DONE", null, id, ticket.propertyId(), ticket.unitId()));
        }
        return get(id);
    }

    /** A comment; with {@code visibleToReporter} the reporter sees it in the portal (decision 93). */
    TicketView comment(long id, String text, boolean visibleToReporter) {
        TicketView ticket = get(id);
        requireChangeableProperty(ticket.propertyId());
        tickets.addEvent(id, TicketEventType.COMMENT, text, null, null, null, visibleToReporter, null);
        TicketView commented = get(id);
        notifications.replied(commented);
        if (visibleToReporter && commented.reportedByContactId() != null) {
            events.publishEvent(new TicketReplied(id, commented.reportedByContactId()));
        }
        return commented;
    }

    /**
     * Orders the contractor (decision 58) with an optional cost limit and note (access, contact on site); a new
     * ticket is in progress from then on. The order letter follows with requirement 019.
     */
    TicketView order(long id, int version, long vendorContactId, BigDecimal costLimit, String note) {
        TicketView ticket = requireChangeable(id);
        String vendor = tickets.contactName(vendorContactId)
                .orElseThrow(() -> new FieldValidationException("vendorContactId", "ContactExists"));
        TicketStatus status = ticket.status() == TicketStatus.NEW ? TicketStatus.IN_PROGRESS : ticket.status();
        if (!tickets.order(id, version, vendorContactId, costLimit, clock.instant(), status)) {
            throw new ConcurrentModificationException();
        }
        if (!Objects.equals(ticket.vendorContactId(), vendorContactId)) {
            tickets.addEvent(id, TicketEventType.VENDOR, null, ticket.vendorName(), vendor, null);
        }
        tickets.addEvent(id, TicketEventType.ORDERED, note, null,
                costLimit == null ? null : costLimit.toPlainString(), null);
        if (status != ticket.status()) {
            tickets.addEvent(id, TicketEventType.STATUS, null, ticket.status().name(), status.name(), null);
            events.publishEvent(new TicketStatusChanged(id, ticket.reportedByContactId(), status));
        }
        return get(id);
    }

    /**
     * Turns the defects of a completed move-out protocol into tickets (decision 67), one per defect; defects that
     * already have a ticket are skipped. Returns the new tickets.
     */
    List<TicketView> fromHandover(long protocolId) {
        boolean moveOut = tickets.completedMoveOut(protocolId).orElseThrow(TicketService::notFound);
        if (!moveOut) {
            throw new ConflictException(ProblemCodes.HANDOVER_NOT_COMPLETED,
                    "Only defects of completed move-out protocols become tickets.");
        }
        List<TicketView> created = new java.util.ArrayList<>();
        for (TicketRepository.Defect defect : tickets.openDefects(protocolId)) {
            requireChangeableProperty(defect.propertyId());
            long id = tickets.insert(new TicketData(defect.propertyId(), null, defect.unitId(), null,
                    truncate("Mangel bei Auszug: " + defect.room() + " – " + defect.item(), 200), defect.note(),
                    TicketPriority.NORMAL, null, defect.date(), null, null, null));
            tickets.linkHandoverItem(id, defect.itemId());
            tickets.addEvent(id, TicketEventType.CREATED, "Übergabeprotokoll Auszug", null, null, null);
            created.add(get(id));
        }
        return created;
    }

    private static String truncate(String value, int length) {
        return value.length() <= length ? value : value.substring(0, length);
    }

    /** A bill was linked to the ticket (requirement 012): recorded in the history in the same transaction. */
    @EventListener
    void onBillLinked(TicketBillLinked event) {
        String label = event.invoiceNumber() == null ? event.grossAmount().toPlainString()
                : event.invoiceNumber() + " · " + event.grossAmount().toPlainString();
        tickets.addEvent(event.ticketId(), TicketEventType.BILL_LINKED, null, null, label, null);
    }

    /** A letter to the contractor was written (requirement 019): recorded with its PDF in the same transaction. */
    @EventListener
    void onLetterWritten(TicketLetterWritten event) {
        tickets.addEvent(event.ticketId(), TicketEventType.LETTER, event.subject(), null, null, event.documentId());
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // Helpers

    /**
     * Checks that the place belongs to the property; a component sets its building or unit if none is given, and
     * must lie in the given building or unit otherwise.
     */
    private TicketData validated(TicketData d) {
        if (tickets.propertyArchived(d.propertyId()).isEmpty()) {
            throw new FieldValidationException("propertyId", "PropertyExists");
        }
        requireChangeableProperty(d.propertyId());
        if (d.buildingId() != null && d.unitId() != null) {
            throw new FieldValidationException("unitId", "OnePlace");
        }
        if (d.buildingId() != null && !tickets.buildingOfProperty(d.buildingId(), d.propertyId())) {
            throw new FieldValidationException("buildingId", "UnitOfProperty");
        }
        Long unitBuilding = null;
        if (d.unitId() != null) {
            unitBuilding = tickets.buildingOfUnit(d.unitId(), d.propertyId())
                    .orElseThrow(() -> new FieldValidationException("unitId", "UnitOfProperty"));
        }
        Long buildingId = d.buildingId();
        Long unitId = d.unitId();
        if (d.componentId() != null) {
            ComponentPlace place = tickets.componentPlace(d.componentId())
                    .filter(p -> tickets.buildingOfProperty(p.buildingId(), d.propertyId()))
                    .orElseThrow(() -> new FieldValidationException("componentId", "ComponentOfPlace"));
            if (!componentFits(place, buildingId, unitId, unitBuilding)) {
                throw new FieldValidationException("componentId", "ComponentOfPlace");
            }
            if (buildingId == null && unitId == null) {
                buildingId = place.unitId() == null ? place.buildingId() : null;
                unitId = place.unitId();
            }
        }
        if (d.reportedByContactId() != null && tickets.contactName(d.reportedByContactId()).isEmpty()) {
            throw new FieldValidationException("reportedByContactId", "ContactExists");
        }
        if (d.vendorContactId() != null && tickets.contactName(d.vendorContactId()).isEmpty()) {
            throw new FieldValidationException("vendorContactId", "ContactExists");
        }
        if (d.assigneeId() != null && tickets.userName(d.assigneeId()).isEmpty()) {
            throw new FieldValidationException("assigneeId", "UserExists");
        }
        if (d.reportedAt().isAfter(today())) {
            throw new FieldValidationException("reportedAt", "PastOrPresent");
        }
        return new TicketData(d.propertyId(), buildingId, unitId, d.componentId(), d.title(), d.description(),
                d.priority(), d.reportedByContactId(), d.reportedAt(), d.assigneeId(), d.vendorContactId(),
                d.costLimit());
    }

    /**
     * A component fits a building if it is in it (also in one of its units), and a unit if it is in the unit or a
     * component of the unit's building (e.g. the heating); without place every component of the property fits.
     */
    static boolean componentFits(ComponentPlace component, Long buildingId, Long unitId, Long unitBuilding) {
        if (unitId != null) {
            return unitId.equals(component.unitId())
                    || component.unitId() == null && Objects.equals(unitBuilding, component.buildingId());
        }
        return buildingId == null || buildingId == component.buildingId();
    }

    /** Open tickets of properties that are not archived can be changed. */
    private TicketView requireChangeable(long id) {
        TicketView ticket = get(id);
        requireChangeableProperty(ticket.propertyId());
        if (ticket.status().isClosed()) {
            throw new ConflictException(ProblemCodes.TICKET_CLOSED,
                    "Done and cancelled tickets cannot be changed. Reopen the ticket first.");
        }
        return ticket;
    }

    private void requireChangeableProperty(long propertyId) {
        if (tickets.propertyArchived(propertyId).orElseThrow(TicketService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    private String userName(long userId) {
        return tickets.userName(userId).orElseThrow().orElse(null);
    }

    private String contactName(long contactId) {
        return tickets.contactName(contactId).orElse(null);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
