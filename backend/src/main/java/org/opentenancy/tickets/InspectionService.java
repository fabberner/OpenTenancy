package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.tickets.InspectionRepository.Event;
import org.opentenancy.tickets.InspectionRepository.Filter;
import org.opentenancy.tickets.InspectionRepository.InspectionData;
import org.opentenancy.tickets.InspectionRepository.InspectionView;
import org.opentenancy.tickets.InspectionRepository.Result;
import org.opentenancy.tickets.InspectionRepository.Status;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The inspection and maintenance plan (requirement 175, decisions 467–471). */
@Service
@Transactional
class InspectionService {

    private final InspectionRepository inspections;
    private final ComponentRepository components;
    private final TaskService tasks;
    private final TicketService tickets;
    private final PdfRenderer pdf;
    private final MessageSource messages;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The plan writes tasks, tickets and a PDF.
    InspectionService(InspectionRepository inspections, ComponentRepository components, TaskService tasks,
            TicketService tickets, PdfRenderer pdf, MessageSource messages, ApplicationEventPublisher events,
            Clock clock) {
        this.events = events;
        this.inspections = inspections;
        this.components = components;
        this.tasks = tasks;
        this.tickets = tickets;
        this.pdf = pdf;
        this.messages = messages;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    @Transactional(readOnly = true)
    PageResponse<InspectionView> list(Long propertyId, String kind, Status status, Long responsibleUserId,
            PageQuery query) {
        return inspections.list(new Filter(propertyId, kind, status, responsibleUserId, today()), query);
    }

    @Transactional(readOnly = true)
    InspectionView get(long id) {
        return inspections.find(id).orElseThrow(InspectionService::notFound);
    }

    @Transactional(readOnly = true)
    List<Event> events(long id) {
        get(id);
        return inspections.events(id);
    }

    long create(InspectionData data) {
        InspectionData valid = validated(data);
        long id = inspections.insert(valid);
        tasks.generate();
        return id;
    }

    void update(long id, int version, InspectionData data) {
        InspectionView current = get(id);
        if (current.data().propertyId() != data.propertyId()) {
            throw new FieldValidationException("propertyId", "Unchangeable");
        }
        if (!inspections.update(id, version, validated(data))) {
            throw new ConcurrentModificationException();
        }
        tasks.generate();
    }

    void delete(long id, int version) {
        get(id);
        // Requirement 216: its upcoming appointments are cancelled and the invited contacts told.
        events.publishEvent(new ObjectDeleting(ObjectDeleting.INSPECTION, id));
        if (!inspections.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** What completing records; with defects optionally a new ticket (decision 469). */
    record Completion(LocalDate date, Result result, String note, Long documentId, boolean createTicket) {
    }

    /** Records the inspection, moves the next due date and closes its task; returns the ticket created, if any. */
    Long complete(long id, Completion c, Locale locale) {
        InspectionView inspection = get(id);
        LocalDate date = c.date() == null ? today() : c.date();
        if (date.isAfter(today())) {
            throw new FieldValidationException("date", "NotInFuture");
        }
        if (c.documentId() != null && !inspections.documentOfProperty(c.documentId(),
                inspection.data().propertyId())) {
            throw new FieldValidationException("documentId", "DocumentOfProperty");
        }
        Long ticketId = null;
        if (c.result() == Result.DEFECTS && c.createTicket()) {
            ticketId = tickets.create(ticket(inspection, text(locale, "ticket.defect", inspection.data().name()),
                    c.note())).id();
        }
        inspections.complete(id, date, c.result(), c.note(), c.documentId(), ticketId);
        tasks.generate();
        return ticketId;
    }

    /**
     * Orders the inspection from its service provider (decision 471): a ticket with the provider as contractor, so the
     * contractor order letter and the invoice follow the ticket; recorded on the inspection.
     */
    long order(long id, Locale locale) {
        InspectionView inspection = get(id);
        if (inspection.contractorId() == null) {
            throw new FieldValidationException("responsible", "ServiceProvider");
        }
        long ticketId = tickets.create(ticket(inspection, text(locale, "ticket.order", inspection.data().name()),
                inspection.data().legalBasis())).id();
        inspections.ordered(id, today(), ticketId, null);
        return ticketId;
    }

    private TicketData ticket(InspectionView inspection, String title, String description) {
        InspectionData d = inspection.data();
        return new TicketData(d.propertyId(), d.unitId() == null ? d.buildingId() : null, d.unitId(),
                d.componentId(), title.length() > 200 ? title.substring(0, 200) : title, description,
                TicketPriority.NORMAL, null, today(), null, inspection.contractorId(), null);
    }

    /** The plan of a property as PDF (decision 470). */
    @Transactional(readOnly = true)
    byte[] planPdf(long propertyId, Locale locale) {
        List<InspectionView> plan = inspections.ofProperty(propertyId);
        components.propertyArchived(propertyId).orElseThrow(InspectionService::notFound);
        String propertyName = inspections.propertyName(propertyId);
        LocalDate today = today();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (InspectionView v : plan) {
            Map<String, Object> row = new HashMap<>();
            row.put("name", v.data().name());
            row.put("place", place(v));
            row.put("interval", text(locale, "interval", v.data().intervalMonths()));
            row.put("legalBasis", v.data().legalBasis() == null ? "" : v.data().legalBasis());
            row.put("last", v.lastDone() == null ? (v.data().lastDate() == null ? text(locale, "never")
                    : date(v.data().lastDate(), locale)) : date(v.lastDone().date(), locale) + " – "
                    + text(locale, "result." + v.lastDone().result().name()));
            row.put("proof", v.lastDone() == null ? "–"
                    : text(locale, v.lastDone().documentId() == null ? "proof.no" : "proof.yes"));
            row.put("due", date(v.due(), locale));
            row.put("overdue", v.status(today) == Status.OVERDUE);
            rows.add(row);
        }
        Map<String, Object> variables = new HashMap<>();
        variables.put("title", text(locale, "title", propertyName));
        variables.put("organization", inspections.organizationName());
        variables.put("date", text(locale, "printed", date(today, locale)));
        variables.put("rows", rows);
        variables.put("empty", text(locale, "empty"));
        variables.put("note", text(locale, "note"));
        Map<String, String> head = new HashMap<>();
        for (String key : List.of("name", "place", "interval", "legalBasis", "last", "proof", "due")) {
            head.put(key, text(locale, "head." + key));
        }
        variables.put("head", head);
        return pdf.render("inspection-plan", variables, locale);
    }

    private static String place(InspectionView v) {
        List<String> parts = new ArrayList<>();
        if (v.place() != null) {
            parts.add(v.place());
        }
        if (v.componentName() != null) {
            parts.add(v.componentName());
        }
        return String.join(" · ", parts);
    }

    private static String date(LocalDate date, Locale locale) {
        return Locale.GERMAN.getLanguage().equals(locale.getLanguage())
                ? date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage("inspectionPlan." + key, args, locale);
    }

    private InspectionData validated(InspectionData d) {
        Long buildingId = d.buildingId();
        Long unitId = d.unitId();
        if (d.componentId() != null) {
            var component = components.find(d.componentId())
                    .filter(c -> c.propertyId() == d.propertyId())
                    .orElseThrow(() -> new FieldValidationException("componentId", "ComponentOfProperty"));
            buildingId = component.buildingId();
            unitId = component.unitId();
        } else {
            components.propertyArchived(d.propertyId())
                    .orElseThrow(() -> new FieldValidationException("propertyId", "PropertyExists"));
            if (buildingId != null && !components.buildingOfProperty(buildingId, d.propertyId())) {
                throw new FieldValidationException("buildingId", "BuildingOfProperty");
            }
            if (unitId != null && !components.unitOfProperty(unitId, d.propertyId())) {
                throw new FieldValidationException("unitId", "UnitOfProperty");
            }
            if (unitId != null) {
                buildingId = null;
            }
        }
        if (d.kind() != null && !"MAINTENANCE".equals(d.kind()) && !InspectionCatalogue.contains(d.kind())) {
            throw new FieldValidationException("kind", "Catalogue");
        }
        if (d.responsibleContactId() != null && !inspections.isServiceProvider(d.responsibleContactId())) {
            throw new FieldValidationException("responsibleContactId", "ServiceProvider");
        }
        if (d.serviceContractId() != null && !inspections.contractOfProperty(d.serviceContractId(),
                d.propertyId())) {
            throw new FieldValidationException("serviceContractId", "ContractOfProperty");
        }
        if (d.responsibleUserId() != null && !inspections.userExists(d.responsibleUserId())) {
            throw new FieldValidationException("responsibleUserId", "UserExists");
        }
        if (d.lastDate() != null && d.lastDate().isAfter(today())) {
            throw new FieldValidationException("lastDate", "NotInFuture");
        }
        return new InspectionData(d.propertyId(), buildingId, unitId, d.componentId(), d.kind(), d.name(),
                d.intervalMonths(), d.leadDays(), d.legalBasis(), d.lastDate(), d.responsibleUserId(),
                d.responsibleContactId(), d.serviceContractId(), d.notes());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
