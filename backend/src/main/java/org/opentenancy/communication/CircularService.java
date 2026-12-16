package org.opentenancy.communication;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.communication.CircularAudience.Channel;
import org.opentenancy.communication.CircularAudience.Reach;
import org.opentenancy.communication.CircularAudience.Scope;
import org.opentenancy.communication.CircularRepository.Circular;
import org.opentenancy.communication.CircularRepository.NewCircular;
import org.opentenancy.communication.CircularRepository.PropertyFacts;
import org.opentenancy.communication.CircularRepository.Recipient;
import org.opentenancy.communication.CircularRepository.Translation;
import org.opentenancy.communication.EmailDispatch.Queued;
import org.opentenancy.communication.LetterDataRepository.LetterData;
import org.opentenancy.communication.LetterTemplateRepository.LetterTemplate;
import org.opentenancy.communication.TemplateRenderer.Rendered;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Circulars to the tenants of a property (requirement 178, decisions 488–493): one text from a circular template goes
 * through the portal, by email, as letter to households reached by neither, and as stairwell notice per building. A sent
 * circular cannot be changed; withdrawing removes it from the portal.
 */
@Service
@Transactional
class CircularService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    /** Display period without event date (decision 490). */
    private static final int DEFAULT_DAYS = 14;

    private final CircularRepository circulars;
    private final LetterTemplateService templates;
    private final LetterDataRepository data;
    private final LetterPdf pdf;
    private final EmailDispatch emails;
    private final DocumentArchive documents;
    private final CorrespondenceLanguages languages;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @SuppressWarnings("java:S107") // A circular uses every channel of the correspondence.
    CircularService(CircularRepository circulars, LetterTemplateService templates, LetterDataRepository data,
            LetterPdf pdf, EmailDispatch emails, DocumentArchive documents, CorrespondenceLanguages languages,
            ApplicationEventPublisher events, Clock clock) {
        this.circulars = circulars;
        this.templates = templates;
        this.data = data;
        this.pdf = pdf;
        this.emails = emails;
        this.documents = documents;
        this.languages = languages;
        this.events = events;
        this.clock = clock;
    }

    /** The circular as entered in the dialog; the text may contain the placeholders of the category CIRCULAR. */
    record Draft(long propertyId, Long templateId, String subject, String body, LocalDate eventDate,
            LocalTime fromTime, LocalTime toTime, String place, LocalDate referenceDate, LocalDate visibleFrom,
            LocalDate visibleTo, Set<Channel> channels, boolean includeOwners, Set<Long> buildingIds,
            Set<Long> unitIds, Long appointmentId, Long inspectionId) {

        @Override
        public String toString() {
            return "Draft[propertyId=" + propertyId + ", channels=" + channels + ", redacted]";
        }
    }

    /** A household of the preview with the channels it gets. */
    record Household(Long leaseId, Long contactId, String name, Set<Channel> channels, String language) {

        @Override
        public String toString() {
            return "Household[leaseId=" + leaseId + ", contactId=" + contactId + ", redacted]";
        }
    }

    record Preview(String subject, Rendered text, List<String> missing, String language, List<Household> households,
            List<String> buildings, LocalDate visibleFrom, LocalDate visibleTo) {
    }

    // Reading

    @Transactional(readOnly = true)
    PageResponse<Circular> list(CircularRepository.Filter filter, PageQuery query) {
        return circulars.list(filter, query);
    }

    @Transactional(readOnly = true)
    Circular get(long id) {
        return circulars.find(id).orElseThrow(CircularService::notFound);
    }

    @Transactional(readOnly = true)
    List<Recipient> recipients(long id) {
        get(id);
        return circulars.recipients(id);
    }

    @Transactional(readOnly = true)
    DocumentArchive.Attachment file(long id, boolean notice) {
        Circular circular = get(id);
        Long documentId = notice ? circular.noticeDocumentId() : circular.lettersDocumentId();
        if (documentId == null) {
            throw notFound();
        }
        return documents.attachment(documentId);
    }

    // Preview and sending

    /** Not read-only: finding the template of the other language creates missing shipped templates. */
    Preview preview(Draft draft) {
        Prepared prepared = prepare(draft);
        List<Household> households = prepared.households().stream()
                .map(h -> new Household(h.leaseId(), h.contactId(), h.name(), h.channels(), h.language().code()))
                .toList();
        List<String> buildings = prepared.buildings().stream().map(this::buildingName).toList();
        return new Preview(prepared.main().subject(), prepared.main(), List.copyOf(prepared.main().missing()),
                prepared.language().code(), households, buildings, prepared.visibleFrom(), prepared.visibleTo());
    }

    long send(Draft draft) {
        Prepared prepared = prepare(draft);
        boolean anyRecipient = prepared.households().stream().anyMatch(h -> !h.channels().isEmpty());
        if (!anyRecipient && !draft.channels().contains(Channel.NOTICE)) {
            throw new ConflictException(ProblemCodes.NO_RECIPIENTS,
                    "Nobody gets this circular on the reference date with the chosen channels.");
        }
        Translation translation = prepared.translation() == null ? null
                : new Translation(prepared.translation().language().code(),
                        prepared.translation().text().subject(), body(prepared.translation().text()));
        long id = circulars.insert(new NewCircular(draft.propertyId(), prepared.main().subject(),
                body(prepared.main()), prepared.language().code(), prepared.templateCode(), translation,
                prepared.referenceDate(), prepared.visibleFrom(), prepared.visibleTo(), draft.channels(),
                draft.includeOwners(), draft.buildingIds(), draft.unitIds(), draft.appointmentId(),
                draft.inspectionId()));
        LocalDate today = LocalDate.now(clock);
        Set<Long> portalContacts = new LinkedHashSet<>();
        List<byte[]> letters = new ArrayList<>();
        for (Target household : prepared.households()) {
            Localized text = prepared.textFor(household.language());
            String language = text.language().code();
            for (Map.Entry<Long, Long> account : household.portalAccounts().entrySet()) {
                if (household.channels().contains(Channel.PORTAL)) {
                    circulars.insertRecipient(id, household.leaseId(), household.contactId(), Channel.PORTAL,
                            household.language().code(), account.getValue(), null);
                    portalContacts.add(account.getKey());
                }
            }
            if (household.channels().contains(Channel.EMAIL)) {
                Queued queued = emails.queue(EmailSource.CIRCULAR, id, household.leaseId(), household.contactId(),
                        household.letter().recipient(), text.text().subject(), text.text().plainText(), List.of());
                circulars.insertRecipient(id, household.leaseId(), household.contactId(), Channel.EMAIL, language,
                        null, queued.emailId());
            }
            if (household.channels().contains(Channel.LETTER)) {
                letters.add(DocumentLanguage.call(text.language(), () -> pdf.render(
                        household.letter().recipient().addressLines(), today, text.text())));
                circulars.insertRecipient(id, household.leaseId(), household.contactId(), Channel.LETTER, language,
                        null, null);
            }
        }
        Long lettersDocument = letters.isEmpty() ? null
                : store(draft.propertyId(), fileName("Rundschreiben-Briefe", today), PdfRenderer.merge(letters),
                        DocumentCategory.LETTER);
        Long noticeDocument = null;
        if (draft.channels().contains(Channel.NOTICE)) {
            List<String> buildings = prepared.buildings().stream().map(this::buildingName).toList();
            byte[] notice = DocumentLanguage.call(prepared.language(), () -> pdf.notice(prepared.main(),
                    buildings.isEmpty() ? List.of(prepared.property().name()) : buildings, data.sender().name(),
                    data.sender().replyTo(), today));
            noticeDocument = store(draft.propertyId(), fileName("Aushang", today), notice, DocumentCategory.OTHER);
        }
        circulars.setDocuments(id, lettersDocument, noticeDocument);
        if (!portalContacts.isEmpty()) {
            events.publishEvent(new CircularPublished(id, portalContacts));
        }
        return id;
    }

    void withdraw(long id, int version) {
        Circular circular = get(id);
        if (circular.status() == CircularRepository.Status.WITHDRAWN) {
            return;
        }
        if (!circulars.withdraw(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    // Preparation

    /** A household with its letter data (address, email addresses), portal accounts and channels. */
    private record Target(Long leaseId, Long contactId, String name, LetterData letter, Map<Long, Long> portalAccounts,
            Set<Channel> channels, Language language) {
    }

    private record Localized(Language language, Rendered text) {
    }

    private record Prepared(PropertyFacts property, String templateCode, Language language, Rendered main,
            Localized translation, LocalDate referenceDate, LocalDate visibleFrom, LocalDate visibleTo,
            List<Target> households, List<Long> buildings) {

        Localized textFor(Language household) {
            return translation != null && translation.language() == household ? translation
                    : new Localized(language, main);
        }
    }

    private Prepared prepare(Draft draft) {
        if (draft.channels() == null || draft.channels().isEmpty()) {
            throw new FieldValidationException("channels", "NotEmpty");
        }
        PropertyFacts property = circulars.property(draft.propertyId())
                .orElseThrow(() -> new FieldValidationException("propertyId", "PropertyExists"));
        if (draft.appointmentId() != null && !circulars.appointmentExists(draft.appointmentId())) {
            throw new FieldValidationException("appointmentId", "AppointmentExists");
        }
        if (draft.inspectionId() != null && !circulars.inspectionExists(draft.inspectionId())) {
            throw new FieldValidationException("inspectionId", "InspectionExists");
        }
        Scope scope = new Scope(orEmpty(draft.buildingIds()), orEmpty(draft.unitIds()));
        if (!property.buildingIds().containsAll(scope.buildingIds())) {
            throw new FieldValidationException("buildingIds", "BuildingOfProperty");
        }
        if (!property.buildingOfUnit().keySet().containsAll(scope.unitIds())) {
            throw new FieldValidationException("unitIds", "UnitOfProperty");
        }
        if (!TemplateRenderer.unknown(draft.subject(), TemplateCategory.CIRCULAR).isEmpty()) {
            throw new FieldValidationException("subject", "UnknownPlaceholder");
        }
        if (!TemplateRenderer.unknown(draft.body(), TemplateCategory.CIRCULAR).isEmpty()) {
            throw new FieldValidationException("body", "UnknownPlaceholder");
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate referenceDate = draft.referenceDate() != null ? draft.referenceDate() : today;
        LocalDate visibleFrom = draft.visibleFrom() != null ? draft.visibleFrom() : today;
        LocalDate visibleTo = draft.visibleTo() != null ? draft.visibleTo()
                : draft.eventDate() != null && draft.eventDate().isAfter(visibleFrom) ? draft.eventDate().plusDays(1)
                : visibleFrom.plusDays(DEFAULT_DAYS);
        if (visibleTo.isBefore(visibleFrom)) {
            throw new FieldValidationException("visibleTo", "NotBeforeFrom");
        }

        LetterTemplate template = null;
        if (draft.templateId() != null) {
            template = templates.get(draft.templateId());
            if (template.category() != TemplateCategory.CIRCULAR) {
                throw new ConflictException(ProblemCodes.TEMPLATE_CATEGORY, "Circulars use circular templates.");
            }
        }
        Language language = template != null ? Language.of(template.language()).orElse(Language.DE)
                : languages.organization();
        Map<String, String> values = new HashMap<>();
        values.put("organization.name", data.sender().name());
        values.put("property.name", property.name());
        values.put("property.address", property.address());
        values.put("circular.from", draft.fromTime() == null ? "" : TIME.format(draft.fromTime()));
        values.put("circular.to", draft.toTime() == null ? "" : TIME.format(draft.toTime()));
        values.put("circular.place", draft.place() == null ? "" : draft.place());
        Rendered main = render(draft.subject(), draft.body(), language, values, draft.eventDate(), today);
        Localized translation = translation(template, draft, values, today);

        Set<Channel> chosen = EnumSet.copyOf(draft.channels());
        List<Target> households = new ArrayList<>();
        for (long leaseId : CircularAudience.leases(circulars.leaseCandidates(draft.propertyId()), referenceDate,
                scope)) {
            LetterData letter = data.forLease(leaseId, referenceDate).orElseThrow();
            Map<Long, Long> accounts = circulars.portalAccounts(new LinkedHashSet<>(
                    circulars.tenants(leaseId, referenceDate)));
            Set<Channel> channels = CircularAudience.channels(chosen,
                    new Reach(!letter.recipient().emails().isEmpty(), !accounts.isEmpty()));
            String name = letter.values().get("lease.reference") + " – " + letter.values().get("tenant.names");
            households.add(new Target(leaseId, null, name, letter, accounts, channels, languages.forLease(leaseId)));
        }
        if (draft.includeOwners()) {
            for (long contactId : CircularAudience.owners(circulars.ownerCandidates(draft.propertyId()),
                    referenceDate, scope)) {
                LetterData letter = data.forContact(contactId, referenceDate).orElseThrow();
                Map<Long, Long> accounts = circulars.portalAccounts(Set.of(contactId));
                Set<Channel> channels = CircularAudience.channels(chosen,
                        new Reach(!letter.recipient().emails().isEmpty(), !accounts.isEmpty()));
                households.add(new Target(null, contactId, letter.values().get("contact.name"), letter, accounts,
                        channels, languages.forContact(contactId)));
            }
        }
        List<Long> buildings = chosen.contains(Channel.NOTICE)
                ? CircularAudience.noticeBuildings(scope, property.buildingOfUnit(), property.buildingIds())
                : List.of();
        return new Prepared(property, template == null ? null : template.code(), language, main, translation,
                referenceDate, visibleFrom, visibleTo, households, buildings);
    }

    /** The other language of an unchanged shipped template (requirement 057), rendered with the same values. */
    private Localized translation(LetterTemplate template, Draft draft, Map<String, String> values, LocalDate today) {
        if (template == null || template.code() == null
                || !template.subject().strip().equals(draft.subject().strip())
                || !template.body().strip().equals(draft.body().strip())) {
            return null;
        }
        Language other = Language.of(template.language()).orElse(Language.DE) == Language.DE ? Language.EN
                : Language.DE;
        Optional<LetterTemplate> twin = templates.twin(template, other.code());
        return twin.map(t -> new Localized(other,
                render(t.subject(), t.body(), other, values, draft.eventDate(), today))).orElse(null);
    }

    private static Rendered render(String subject, String body, Language language, Map<String, String> values,
            LocalDate eventDate, LocalDate today) {
        return DocumentLanguage.call(language, () -> {
            Map<String, String> localized = new HashMap<>(values);
            localized.put("date.today", LetterFacts.date(today));
            localized.put("circular.date", eventDate == null ? "" : LetterFacts.date(eventDate));
            return TemplateRenderer.render(subject, body, localized);
        });
    }

    /** The rendered text as stored: paragraphs with {@code **bold**} kept, so the portal shows the same text. */
    private static String body(Rendered text) {
        StringBuilder body = new StringBuilder();
        for (TemplateRenderer.Paragraph paragraph : text.paragraphs()) {
            if (!body.isEmpty()) {
                body.append("\n\n");
            }
            paragraph.spans().forEach(s -> body.append(s.bold() ? "**" + s.text() + "**" : s.text()));
        }
        return body.toString();
    }

    private String buildingName(long buildingId) {
        return circulars.building(buildingId)
                .map(b -> b.address() != null ? b.address() : b.name()).orElse("");
    }

    private long store(long propertyId, String fileName, byte[] file, DocumentCategory category) {
        return documents.storeForProperty(propertyId, null, fileName, file.length, new ByteArrayResource(file),
                category);
    }

    private static String fileName(String prefix, LocalDate date) {
        return prefix + "-" + date + ".pdf";
    }

    private static Set<Long> orEmpty(Set<Long> ids) {
        return ids == null ? Set.of() : ids;
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
