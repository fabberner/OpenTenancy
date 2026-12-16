package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.pdf.Thumbnails;
import org.opentenancy.tickets.ChecklistTemplateRepository.ChecklistTemplate;
import org.opentenancy.tickets.InspectionRepository.Result;
import org.opentenancy.tickets.InspectionService.Completion;
import org.opentenancy.tickets.ShippedChecklists.Point;
import org.opentenancy.tickets.ShippedChecklists.Section;
import org.opentenancy.tickets.SiteInspectionRepository.Item;
import org.opentenancy.tickets.SiteInspectionRepository.ItemData;
import org.opentenancy.tickets.SiteInspectionRepository.Photo;
import org.opentenancy.tickets.SiteInspectionRepository.PropertyInfo;
import org.opentenancy.tickets.SiteInspectionRepository.SiteInspection;
import org.opentenancy.tickets.SiteInspectionRepository.Start;
import org.opentenancy.tickets.SiteInspectionRepository.Status;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Site inspections on the phone or tablet (requirement 179, decisions 494–499, ADR-053): the checklist is copied at
 * the start, the walk-through belongs to one device, items and photos are upserted by client-generated IDs, and
 * completing turns the defects into tickets and writes the protocol PDF.
 */
@Service
@Transactional
class SiteInspectionService {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final int THUMBNAIL_WIDTH = 360;

    private final SiteInspectionRepository inspections;
    private final ChecklistTemplateService templates;
    private final TicketService tickets;
    private final InspectionService plan;
    private final DocumentArchive documents;
    private final PdfRenderer pdf;
    private final MessageSource messages;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Completing writes tickets, documents, the plan and a PDF.
    SiteInspectionService(SiteInspectionRepository inspections, ChecklistTemplateService templates,
            TicketService tickets, InspectionService plan, DocumentArchive documents, PdfRenderer pdf,
            MessageSource messages, Clock clock) {
        this.inspections = inspections;
        this.templates = templates;
        this.tickets = tickets;
        this.plan = plan;
        this.documents = documents;
        this.pdf = pdf;
        this.messages = messages;
        this.clock = clock;
    }

    /** The device that sends a change (decision 495): a random ID kept in the browser or app and a readable name. */
    record Device(String id, String name) {
    }

    /** What to do with a defect on completion (decision 496). */
    enum DefectAction {
        TICKET, ADD, NONE
    }

    record DefectDecision(UUID clientId, DefectAction action, Long ticketId) {
    }

    record Completed(SiteInspection inspection, List<Long> ticketIds) {
    }

    @Transactional(readOnly = true)
    SiteInspection get(long id) {
        return inspections.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    List<Item> items(long id) {
        get(id);
        return inspections.items(id);
    }

    @Transactional(readOnly = true)
    PageResponse<SiteInspection> list(long propertyId, PageQuery query) {
        return inspections.list(propertyId, query);
    }

    /** Starts a walk-through: the checklist is copied, the walk-through belongs to this device (decision 495). */
    long start(long propertyId, long templateId, List<Long> buildingIds, Long inspectionId, Device device) {
        PropertyInfo property = inspections.property(propertyId)
                .orElseThrow(() -> new FieldValidationException("propertyId", "PropertyExists"));
        if (property.archived()) {
            throw new FieldValidationException("propertyId", "Archived");
        }
        if (!property.buildingIds().containsAll(buildingIds)) {
            throw new FieldValidationException("buildingIds", "BuildingOfProperty");
        }
        if (inspectionId != null && !inspections.inspectionOfProperty(inspectionId, propertyId)) {
            throw new FieldValidationException("inspectionId", "InspectionOfProperty");
        }
        inspections.running(propertyId).ifPresent(running -> {
            throw new ConflictException(ProblemCodes.SITE_INSPECTION_RUNNING,
                    "The property has a site inspection in progress (" + running + ").");
        });
        ChecklistTemplate template = templates.get(templateId);
        long id = inspections.insert(new Start(propertyId, template.name(), template.language(),
                buildingIds.stream().distinct().toList(), device.id(), device.name(), inspectionId));
        int position = 0;
        for (Section section : template.sections()) {
            for (Point point : section.points()) {
                inspections.insertItem(id, UUID.randomUUID(), position++, section.title(), point.text(),
                        point.hint());
            }
        }
        return id;
    }

    /**
     * Saves the result of a point or an extra defect; repeated sends of the same change are harmless (ADR-053). An
     * unknown client ID adds an extra defect.
     */
    void saveItem(long id, UUID clientId, ItemData data, Device device) {
        SiteInspection inspection = requireOwnDevice(id, device);
        ItemData valid = validItem(inspection, data);
        var itemId = inspections.itemId(id, clientId);
        if (itemId.isEmpty()) {
            if (valid.text() == null || valid.text().isBlank()) {
                throw new FieldValidationException("text", "NotBlank");
            }
            inspections.insertExtra(id, clientId, valid);
            inspections.updateItem(inspections.itemId(id, clientId).orElseThrow(), valid);
            return;
        }
        Item item = item(id, clientId);
        if (item.extra()) {
            inspections.updateExtra(itemId.get(), valid);
        } else {
            inspections.updateItem(itemId.get(), valid);
        }
    }

    /** Removes an extra defect; points of the checklist stay. Unknown IDs are ignored (a repeated send). */
    void deleteItem(long id, UUID clientId, Device device) {
        requireOwnDevice(id, device);
        inspections.items(id).stream().filter(i -> i.clientId().equals(clientId)).findFirst().ifPresent(item -> {
            if (!item.extra()) {
                throw new FieldValidationException("clientId", "ChecklistPoint");
            }
            item.photos().forEach(this::deletePhotoDocument);
            inspections.deleteItem(item.id());
        });
    }

    /** Stores a photo of an item as picture of the property; a second upload of the same photo is ignored. */
    long savePhoto(long id, UUID itemClientId, UUID photoClientId, String fileName, byte[] content, Device device) {
        SiteInspection inspection = requireOwnDevice(id, device);
        long itemId = inspections.itemId(id, itemClientId)
                .orElseThrow(() -> new FieldValidationException("clientId", "ItemExists"));
        var existing = inspections.photo(itemId, photoClientId);
        if (existing.isPresent()) {
            return Objects.requireNonNullElse(existing.get().documentId(), 0L);
        }
        if (!documents.accepts(fileName, content) || !isImage(fileName)) {
            throw new FieldValidationException("file", "Image");
        }
        long documentId = documents.storeForProperty(inspection.propertyId(), null, fileName, content.length,
                new ByteArrayResource(content), DocumentCategory.PICTURE);
        inspections.insertPhoto(itemId, photoClientId, documentId);
        return documentId;
    }

    void deletePhoto(long id, UUID itemClientId, UUID photoClientId, Device device) {
        requireOwnDevice(id, device);
        inspections.itemId(id, itemClientId).flatMap(itemId -> inspections.photo(itemId, photoClientId))
                .ifPresent(this::deletePhotoDocument);
    }

    /** Another device takes over (decision 495); the old one is refused on its next sync. */
    SiteInspection takeOver(long id, Device device) {
        requireOpen(get(id));
        inspections.takeOver(id, device.id(), device.name());
        return get(id);
    }

    /** Cancels the walk-through; its photos are deleted (ADR-053). */
    void cancel(long id) {
        requireOpen(get(id));
        inspections.items(id).forEach(item -> item.photos().forEach(this::deletePhotoDocument));
        inspections.cancel(id);
    }

    /**
     * Completes the walk-through (decisions 496–498): every defect becomes a ticket, is added to an open ticket or
     * stays without one; the photos of a defect move to its ticket; the protocol PDF is stored with the property and
     * completes the planned site inspection.
     */
    Completed complete(long id, String participants, String weather, List<DefectDecision> decisions,
            Device device) {
        SiteInspection inspection = requireOwnDevice(id, device);
        Locale locale = Locale.forLanguageTag(inspection.language());
        LocalDate today = LocalDate.now(clock.withZone(BERLIN));
        Map<UUID, DefectDecision> byItem = new HashMap<>();
        decisions.forEach(d -> byItem.put(d.clientId(), d));
        List<Long> ticketIds = new ArrayList<>();
        List<Item> items = inspections.items(id);
        for (Item item : items) {
            if (item.result() != SiteInspectionRepository.Result.DEFECT) {
                continue;
            }
            DefectDecision decision = byItem.getOrDefault(item.clientId(),
                    new DefectDecision(item.clientId(), DefectAction.TICKET, null));
            Long ticketId = switch (decision.action()) {
                case TICKET -> createTicket(inspection, item, today);
                case ADD -> addToTicket(inspection, item, decision.ticketId(), today, locale);
                case NONE -> null;
            };
            if (ticketId != null) {
                inspections.setTicket(item.id(), ticketId);
                movePhotos(item, ticketId, locale, today);
                if (!ticketIds.contains(ticketId)) {
                    ticketIds.add(ticketId);
                }
            }
        }
        items = inspections.items(id);
        SiteInspection withParticipants = withDetails(inspection, participants, weather);
        byte[] protocol = protocol(withParticipants, items, locale, today);
        long documentId = documents.storeForProperty(inspection.propertyId(), null,
                text(locale, "fileName", inspection.propertyName(), date(today, locale)), protocol.length,
                new ByteArrayResource(protocol), DocumentCategory.PROTOCOL);
        Long inspectionId = inspection.inspectionId() != null ? inspection.inspectionId()
                : inspections.plannedInspection(inspection.propertyId()).orElse(null);
        if (inspectionId != null) {
            long defects = items.stream().filter(i -> i.result() == SiteInspectionRepository.Result.DEFECT).count();
            plan.complete(inspectionId, new Completion(today, defects == 0 ? Result.OK : Result.DEFECTS,
                    defects == 0 ? null : text(locale, "inspectionNote", defects), documentId, false), locale);
        }
        inspections.complete(id, blank(participants), blank(weather), documentId, inspectionId);
        return new Completed(get(id), ticketIds);
    }

    private Long createTicket(SiteInspection inspection, Item item, LocalDate today) {
        String title = item.text().length() > 200 ? item.text().substring(0, 200) : item.text();
        List<String> description = new ArrayList<>();
        if (item.note() != null) {
            description.add(item.note());
        }
        if (item.place() != null) {
            description.add(item.place());
        }
        TicketData data = new TicketData(inspection.propertyId(), item.unitId() == null ? item.buildingId() : null,
                item.unitId(), null, title, description.isEmpty() ? null : String.join("\n\n", description),
                item.priority() == null ? TicketPriority.NORMAL : item.priority(), null, today, null, null, null);
        return tickets.create(data).id();
    }

    private Long addToTicket(SiteInspection inspection, Item item, Long ticketId, LocalDate today,
            Locale locale) {
        if (ticketId == null || !inspections.openTicketOfProperty(ticketId, inspection.propertyId())) {
            throw new FieldValidationException("ticketId", "OpenTicketOfProperty");
        }
        String what = item.note() == null ? item.text() : item.text() + " – " + item.note();
        tickets.comment(ticketId, text(locale, "ticketComment", date(today, locale), what), false);
        return ticketId;
    }

    /** The photos of a defect belong to its ticket from now on (no second copy with the property). */
    private void movePhotos(Item item, long ticketId, Locale locale, LocalDate today) {
        for (Photo photo : item.photos()) {
            if (photo.documentId() == null) {
                continue;
            }
            Attachment file = documents.attachment(photo.documentId());
            long copy = documents.storeForTicket(ticketId, file.fileName(), file.content(), DocumentCategory.PICTURE,
                    text(locale, "photoDescription", date(today, locale)));
            documents.delete(photo.documentId());
            inspections.setPhotoDocument(photo.id(), copy);
        }
    }

    private void deletePhotoDocument(Photo photo) {
        if (photo.documentId() != null) {
            documents.delete(photo.documentId());
        }
        inspections.deletePhoto(photo.id());
    }

    /** The protocol (decision 497): facts, every point with its result, notes, places, photos and tickets. */
    byte[] protocol(SiteInspection inspection, List<Item> items, Locale locale, LocalDate date) {
        Map<Long, String> buildings = inspections.buildingNames(inspection.propertyId());
        Map<Long, String> units = inspections.unitNames(inspection.propertyId());
        List<Map<String, String>> facts = new ArrayList<>();
        fact(facts, text(locale, "head.date"), date(date, locale));
        fact(facts, text(locale, "head.checklist"), inspection.templateName());
        fact(facts, text(locale, "head.buildings"), inspection.buildingIds().isEmpty()
                ? text(locale, "allBuildings")
                : String.join(", ", inspection.buildingIds().stream().map(buildings::get).filter(Objects::nonNull)
                        .toList()));
        fact(facts, text(locale, "head.participants"), inspection.participants());
        fact(facts, text(locale, "head.weather"), inspection.weather());
        fact(facts, text(locale, "head.by"), inspection.deviceUserName());
        long defects = items.stream().filter(i -> i.result() == SiteInspectionRepository.Result.DEFECT).count();
        long notChecked = items.stream().filter(i -> i.result() == null
                || i.result() == SiteInspectionRepository.Result.NOT_CHECKED).count();
        fact(facts, text(locale, "head.summary"), text(locale, "summary", items.size() - notChecked, defects,
                notChecked));
        Map<String, List<Map<String, Object>>> sections = new LinkedHashMap<>();
        for (Item item : items) {
            String title = item.extra() ? text(locale, "extra") : item.section();
            sections.computeIfAbsent(title, k -> new ArrayList<>()).add(row(item, buildings, units, locale));
        }
        List<Map<String, Object>> sectionRows = new ArrayList<>();
        sections.forEach((title, rows) -> sectionRows.add(Map.of("title", title, "items", rows)));
        Map<String, Object> variables = new HashMap<>();
        variables.put("title", text(locale, "title", inspection.propertyName(), date(date, locale)));
        variables.put("organization", inspections.organizationName());
        variables.put("facts", facts);
        variables.put("sections", sectionRows);
        return pdf.render("site-inspection", variables, locale);
    }

    private Map<String, Object> row(Item item, Map<Long, String> buildings, Map<Long, String> units,
            Locale locale) {
        Map<String, Object> row = new HashMap<>();
        boolean defect = item.result() == SiteInspectionRepository.Result.DEFECT;
        row.put("text", item.text());
        row.put("defect", defect);
        row.put("result", text(locale, "result."
                + (item.result() == null ? SiteInspectionRepository.Result.NOT_CHECKED : item.result()).name()));
        row.put("note", item.note());
        List<String> detail = new ArrayList<>();
        if (defect) {
            List<String> place = new ArrayList<>();
            if (item.buildingId() != null && buildings.containsKey(item.buildingId())) {
                place.add(buildings.get(item.buildingId()));
            }
            if (item.unitId() != null && units.containsKey(item.unitId())) {
                place.add(units.get(item.unitId()));
            }
            if (item.place() != null) {
                place.add(item.place());
            }
            if (!place.isEmpty()) {
                detail.add(text(locale, "place") + ": " + String.join(", ", place));
            }
            if (item.priority() != null) {
                detail.add(text(locale, "priority") + ": " + text(locale, "priority." + item.priority().name()));
            }
            if (item.ticketNumber() != null) {
                detail.add(text(locale, "ticket", "T-%06d".formatted(item.ticketNumber())));
            }
        }
        row.put("detail", String.join(" · ", detail));
        List<String> photos = new ArrayList<>();
        for (Photo photo : item.photos()) {
            if (defect && photo.documentId() != null) {
                Attachment file = documents.attachment(photo.documentId());
                String uri = Thumbnails.dataUri(file.content(), file.mimeType(), THUMBNAIL_WIDTH);
                if (uri != null) {
                    photos.add(uri);
                }
            }
        }
        row.put("photos", photos);
        return row;
    }

    private static void fact(List<Map<String, String>> facts, String label, String value) {
        if (value != null && !value.isBlank()) {
            facts.add(Map.of("label", label, "value", value));
        }
    }

    private static SiteInspection withDetails(SiteInspection s, String participants, String weather) {
        return new SiteInspection(s.id(), s.propertyId(), s.propertyName(), s.templateName(), s.language(),
                s.buildingIds(), s.status(), s.deviceId(), s.deviceName(), s.deviceSince(), s.deviceUserName(),
                blank(participants), blank(weather), s.completedAt(), s.documentId(), s.inspectionId(), s.createdAt(),
                s.defects(), s.answered(), s.items(), s.version());
    }

    private ItemData validItem(SiteInspection inspection, ItemData d) {
        Map<Long, String> units = inspections.unitNames(inspection.propertyId());
        if (d.buildingId() != null && !inspections.buildingNames(inspection.propertyId()).containsKey(d.buildingId())) {
            throw new FieldValidationException("buildingId", "BuildingOfProperty");
        }
        if (d.unitId() != null && !units.containsKey(d.unitId())) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
        return new ItemData(d.position(), d.section() == null ? "" : d.section(), d.text(), d.result(),
                blank(d.note()), blank(d.place()), d.buildingId(), d.unitId(), d.priority());
    }

    private Item item(long id, UUID clientId) {
        return inspections.items(id).stream().filter(i -> i.clientId().equals(clientId)).findFirst().orElseThrow();
    }

    private SiteInspection requireOwnDevice(long id, Device device) {
        SiteInspection inspection = get(id);
        requireOpen(inspection);
        if (!inspection.deviceId().equals(device.id())) {
            throw new ConflictException(ProblemCodes.SITE_INSPECTION_OTHER_DEVICE,
                    "The site inspection was taken over on another device.");
        }
        return inspection;
    }

    private static void requireOpen(SiteInspection inspection) {
        if (inspection.status() != Status.IN_PROGRESS) {
            throw new ConflictException(ProblemCodes.SITE_INSPECTION_CLOSED,
                    "The site inspection is completed or cancelled.");
        }
    }

    private static boolean isImage(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp");
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String date(LocalDate date, Locale locale) {
        return Locale.GERMAN.getLanguage().equals(locale.getLanguage())
                ? date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage("siteInspection." + key, args, locale);
    }
}
