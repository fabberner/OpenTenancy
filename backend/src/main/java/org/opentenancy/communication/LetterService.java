package org.opentenancy.communication;

import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.text.Strings;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.opentenancy.communication.EmailDispatch.Queued;
import org.opentenancy.communication.LetterDataRepository.LetterData;
import org.opentenancy.communication.LetterRepository.Channel;
import org.opentenancy.communication.LetterRepository.Filter;
import org.opentenancy.communication.LetterRepository.Letter;
import org.opentenancy.communication.LetterRepository.NewLetter;
import org.opentenancy.communication.LetterTemplateRepository.LetterTemplate;
import org.opentenancy.communication.TemplateRenderer.Rendered;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Writes letters from templates (requirement 019): fills the placeholders for a lease, contact, ticket or rent
 * increase, renders the PDF into the fixed layout, archives it with the lease (or contact, or ticket) and, for email,
 * queues it in the outbox. Serial letters write one letter per lease of a property.
 */
@Service
@Transactional
class LetterService {

    private final LetterRepository letters;
    private final LetterTemplateService templates;
    private final LetterDataRepository data;
    private final LetterPdf pdf;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final PortalAccessCodes portalCodes;
    private final ApplicationEventPublisher events;
    private final CorrespondenceLanguages languages;
    private final Clock clock;
    private final OrganizationNames organizations;
    private final String portalUrl;

    LetterService(LetterRepository letters, LetterTemplateService templates, LetterDataRepository data, LetterPdf pdf,
            DocumentArchive documents, EmailDispatch emails, PortalAccessCodes portalCodes,
            ApplicationEventPublisher events, CorrespondenceLanguages languages, Clock clock,
            OrganizationNames organizations, @Value("${app.public-url}") String publicUrl) {
        this.organizations = organizations;
        this.portalUrl = (publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl)
                + "/portal/join";
        this.portalCodes = portalCodes;
        this.letters = letters;
        this.templates = templates;
        this.data = data;
        this.pdf = pdf;
        this.documents = documents;
        this.emails = emails;
        this.events = events;
        this.languages = languages;
        this.clock = clock;
    }

    /** Whom and what the letter is about: exactly one of lease, contact, ticket (its contractor), rent increase. */
    record Target(Long leaseId, Long contactId, Long ticketId, Long rentIncreaseId) {

        long count() {
            return Stream.of(leaseId, contactId, ticketId, rentIncreaseId).filter(java.util.Objects::nonNull).count();
        }

        static Target lease(long leaseId) {
            return new Target(leaseId, null, null, null);
        }
    }

    /** Text of a letter as edited by the user; it may still contain placeholders. */
    record Draft(Long templateId, String subject, String body) {

        @Override
        public String toString() {
            return "Draft[templateId=" + templateId + ", redacted]";
        }
    }

    /**
     * The filled-in letter for the preview, in {@code language}; {@code recipientLanguage} is the correspondence
     * language, {@code mixedLanguages} says that the tenants of the lease have different ones (decision 162).
     */
    record Preview(List<String> recipient, String salutation, Rendered letter, List<String> emails,
            List<String> withoutEmail, Language language, Language recipientLanguage, boolean mixedLanguages) {

        @Override
        public String toString() {
            return "Preview[redacted]";
        }
    }

    /** A written letter; for email the tenants without address who need the letter by post. */
    record Written(Letter letter, List<String> missing, List<String> withoutEmail) {
    }

    record SerialResult(List<Long> letterIds, int emailed, List<Long> postLetterIds, int german, int english) {
    }

    @Transactional(readOnly = true)
    PageResponse<Letter> list(Filter filter, PageQuery query) {
        return letters.list(filter, query);
    }

    @Transactional(readOnly = true)
    Letter get(long id) {
        return letters.find(id).orElseThrow(LetterService::notFound);
    }

    @Transactional(readOnly = true)
    Preview preview(Target target, Draft draft, TemplateCategory category, Language requested) {
        TemplateCategory effective = category(draft, category);
        RecipientLanguage recipient = recipientLanguage(target, effective);
        Language language = requested != null ? requested : recipient.language();
        return DocumentLanguage.call(language, () -> {
            LetterData letter = load(target, effective);
            Rendered rendered = render(draft, letter, effective, false);
            return new Preview(letter.recipient().addressLines(), letter.recipient().salutation(), rendered,
                    letter.recipient().emails(), letter.recipient().withoutEmail(), language, recipient.language(),
                    recipient.mixed());
        });
    }

    /** The correspondence language of the recipient (requirement 057, decisions 161, 162). */
    record RecipientLanguage(Language language, boolean mixed) {
    }

    private RecipientLanguage recipientLanguage(Target target, TemplateCategory category) {
        LetterData letter = load(target, category);
        if (letter.leaseId() != null) {
            CorrespondenceLanguages.LeaseLanguage lease = languages.lease(letter.leaseId());
            return new RecipientLanguage(lease.language(), lease.mixed());
        }
        if (letter.contactId() != null) {
            return new RecipientLanguage(languages.forContact(letter.contactId()), false);
        }
        return new RecipientLanguage(languages.organization(), false);
    }

    /**
     * Writes the letter in the requested language (default: the recipient's); an English letter can carry the German
     * version of its shipped template as a second PDF (decision 163).
     */
    Written write(Target target, Draft draft, Channel channel, Language requested, boolean attachGermanCopy) {
        TemplateCategory category = category(draft, null);
        Language language = requested != null ? requested : recipientLanguage(target, category).language();
        Draft german = null;
        if (attachGermanCopy && language != Language.DE) {
            german = germanDraft(draft);
        }
        Draft germanDraft = german;
        return DocumentLanguage.call(language, () -> write(target, draft, channel, language, germanDraft));
    }

    /** Checks the letter template and the layout before a run of letters (requirement 217, L41). */
    @Transactional(readOnly = true)
    void requireTemplates() {
        pdf.requireUsable();
    }

    /**
     * The access code letter of the portal (requirement 150, decision 397): the template "Access to the online portal"
     * in the contact's correspondence language, written for post and filed with the contact; the code is created on
     * writing. Only for tenants and owners, and only to a postal address: the contact's current one, else for a tenant
     * of exactly one current lease the unit address (requirement 217, decision 617). Without one it is refused before
     * a code is created, so an existing code stays valid.
     */
    Written writePortalAccess(long contactId) {
        portalCodes.requireInvitable(contactId);
        LocalDate today = LocalDate.now(clock);
        LetterFacts.Address fallback = null;
        if (data.currentAddress(contactId, today).isEmpty()) {
            fallback = data.addressOfOnlyCurrentLease(contactId, today)
                    .orElseThrow(() -> new ConflictException(ProblemCodes.NO_POSTAL_ADDRESS,
                            "The contact has no current postal address. Add one before writing the access code "
                                    + "letter."));
        }
        LetterFacts.Address contactFallback = fallback;
        Language language = languages.forContact(contactId);
        LetterTemplate template = templates.shipped(ShippedTemplates.PORTAL_ACCESS, language.code())
                .or(() -> templates.shipped(ShippedTemplates.PORTAL_ACCESS, Language.DE.code()))
                .orElseThrow(LetterService::notFound);
        return DocumentLanguage.call(language, () -> write(new Target(null, contactId, null, null),
                new Draft(template.id(), template.subject(), template.body()), Channel.POST, language, null,
                contactFallback));
    }

    /** The German twin of the draft's shipped template; a German copy needs one (and no portal access code). */
    private Draft germanDraft(Draft draft) {
        if (draft.templateId() == null) {
            throw new FieldValidationException("attachGermanCopy", "NoGermanTemplate");
        }
        LetterTemplate template = templates.get(draft.templateId());
        LetterTemplate german = templates.twin(template, Language.DE.code())
                .orElseThrow(() -> new FieldValidationException("attachGermanCopy", "NoGermanTemplate"));
        if (TemplateRenderer.placeholders(german.subject() + german.body()).contains(Placeholders.PORTAL_ACCESS_CODE)) {
            throw new FieldValidationException("attachGermanCopy", "PortalAccessCode");
        }
        return new Draft(german.id(), german.subject(), german.body());
    }

    private Written write(Target target, Draft draft, Channel channel, Language language, Draft germanDraft) {
        return write(target, draft, channel, language, germanDraft, null);
    }

    /** {@code contactFallback}: the address of a letter to a contact without a current one (access code letter). */
    private Written write(Target target, Draft draft, Channel channel, Language language, Draft germanDraft,
            LetterFacts.Address contactFallback) {
        TemplateCategory category = category(draft, null);
        LetterData letter = load(target, category, contactFallback);
        Rendered rendered = render(draft, letter, category, true);
        if (channel == Channel.EMAIL && letter.recipient().emails().isEmpty()) {
            throw new ConflictException(ProblemCodes.NO_EMAIL_ADDRESS,
                    "None of the recipients has an email address. Send the letter by post.");
        }
        LocalDate today = LocalDate.now(clock);
        byte[] file = pdf.render(letter.recipient().addressLines(), today, rendered);
        String fileName = fileName(today, rendered.subject());
        long documentId = store(target, letter, fileName, file, rendered.subject());
        if (AccessCodeText.contains(rendered.subject()) || AccessCodeText.contains(rendered.plainText())) {
            documents.restrict(documentId);
        }
        Long germanCopyId = null;
        if (germanDraft != null) {
            germanCopyId = DocumentLanguage.call(Language.DE, () -> {
                LetterData germanLetter = load(target, category);
                Rendered germanRendered = render(germanDraft, germanLetter, category, false);
                byte[] germanFile = pdf.render(germanLetter.recipient().addressLines(), today, germanRendered);
                return store(target, germanLetter, fileName(today, germanRendered.subject()), germanFile,
                        germanRendered.subject());
            });
        }
        long id = letters.insert(new NewLetter(draft.templateId(), letter.leaseId(), letter.contactId(),
                target.ticketId(), target.rentIncreaseId(), rendered.subject(), rendered.plainText(), channel,
                documentId, language.code(), germanCopyId));
        List<String> withoutEmail = List.of();
        if (channel == Channel.EMAIL) {
            List<Long> attachments = germanCopyId == null ? List.of(documentId) : List.of(documentId, germanCopyId);
            Queued queued = emails.queue(EmailSource.LETTER, id, letter.leaseId(), letter.contactId(),
                    letter.recipient(), rendered.subject(), rendered.plainText(), attachments);
            withoutEmail = queued.withoutEmail();
        }
        if (target.ticketId() != null) {
            events.publishEvent(new TicketLetterWritten(target.ticketId(), documentId, rendered.subject()));
        }
        signal(draft, target, letter, id);
        return new Written(get(id), List.copyOf(rendered.missing()), withoutEmail);
    }

    /** A letter from a template completes the matching process step (requirement 062). */
    private void signal(Draft draft, Target target, LetterData letter, long letterId) {
        String code = draft.templateId() == null ? null : templates.get(draft.templateId()).code();
        if (target.ticketId() != null) {
            events.publishEvent(new ProcessSignal("WRITE_LETTER", code, null, null, null,
                    target.ticketId(), "LETTER", letterId));
        } else if (letter.leaseId() != null) {
            events.publishEvent(ProcessSignal.lease("WRITE_LETTER", code, letter.leaseId(), "LETTER", letterId));
        }
    }

    /** Archives the PDF with the ticket, the lease or the contact. */
    private long store(Target target, LetterData letter, String fileName, byte[] file, String subject) {
        long documentId;
        if (target.ticketId() != null) {
            documentId = documents.storeForTicket(target.ticketId(), fileName, file, DocumentCategory.LETTER,
                    subject);
        } else if (letter.leaseId() != null) {
            // Letters to tenants and contacts are shared with the portal when written (decision 92), unless the
            // organization switched that off (requirement 136, decision 374).
            documentId = documents.storeForLease(letter.leaseId(), fileName, file, DocumentCategory.LETTER,
                    subject, lettersInPortal());
        } else {
            documentId = documents.storeForContact(letter.contactId(), fileName, file, DocumentCategory.LETTER,
                    subject, lettersInPortal());
        }
        return documentId;
    }

    private boolean lettersInPortal() {
        return TenantContext.currentTenant().stream().mapToObj(organizations::showLettersInPortal).findFirst()
                .orElse(true);
    }

    /**
     * One letter per lease (decision 64): all current leases of the property or the chosen ones. By email, leases
     * without any tenant email address get the letter by post; their letters are returned for printing.
     */
    SerialResult serial(long propertyId, List<Long> leaseIds, Draft draft, Channel channel) {
        TemplateCategory category = category(draft, null);
        if (category != TemplateCategory.TENANT && category != TemplateCategory.GENERAL) {
            throw new ConflictException(ProblemCodes.TEMPLATE_CATEGORY,
                    "Serial letters use templates for tenants or general templates.");
        }
        List<Long> leases = leaseIds == null || leaseIds.isEmpty()
                ? data.currentLeases(propertyId, LocalDate.now(clock)) : leaseIds;
        List<Long> written = new ArrayList<>();
        List<Long> post = new ArrayList<>();
        int emailed = 0;
        int english = 0;
        for (long leaseId : leases) {
            if (data.propertyOfLease(leaseId).filter(p -> p == propertyId).isEmpty()) {
                throw new FieldValidationException("leaseIds", "LeaseOfProperty");
            }
            boolean byEmail = channel == Channel.EMAIL
                    && !load(Target.lease(leaseId), category).recipient().emails().isEmpty();
            // Each letter in the language of the lease, from the template of that language if the text is unchanged.
            Language language = languages.forLease(leaseId);
            Draft localized = localized(draft, language);
            Written letter = DocumentLanguage.call(language, () -> write(Target.lease(leaseId), localized,
                    byEmail ? Channel.EMAIL : Channel.POST, language, null));
            written.add(letter.letter().id());
            if (language == Language.EN) {
                english++;
            }
            if (byEmail) {
                emailed++;
            } else {
                post.add(letter.letter().id());
            }
        }
        return new SerialResult(written, emailed, post, written.size() - english, english);
    }

    /** The template of the other language for an unchanged template text (serial letters, requirement 057). */
    private Draft localized(Draft draft, Language language) {
        if (draft.templateId() == null) {
            return draft;
        }
        LetterTemplate template = templates.get(draft.templateId());
        boolean unchanged = template.subject().strip().equals(draft.subject().strip())
                && template.body().strip().equals(draft.body().strip());
        if (!unchanged || template.language().equals(language.code())) {
            return draft;
        }
        return templates.twin(template, language.code())
                .map(t -> new Draft(t.id(), t.subject(), t.body())).orElse(draft);
    }

    /** The PDFs of several letters as one file for printing. */
    @Transactional(readOnly = true)
    byte[] merged(List<Long> ids, boolean withAccessCodes) {
        List<Letter> found = letters.findAll(ids);
        if (found.size() != ids.size() || (!withAccessCodes && found.stream()
                .anyMatch(l -> AccessCodeText.contains(l.subject()) || AccessCodeText.contains(l.body())))) {
            throw notFound();
        }
        return PdfRenderer.merge(found.stream().filter(l -> l.documentId() != null)
                .map(l -> documents.attachment(l.documentId()).content()).toList());
    }

    // Helpers

    private TemplateCategory category(Draft draft, TemplateCategory requested) {
        if (draft.templateId() != null) {
            LetterTemplate template = templates.get(draft.templateId());
            return template.category();
        }
        return requested != null ? requested : TemplateCategory.GENERAL;
    }

    /** Loads the data for the target and checks that the category fits it. */
    private LetterData load(Target target, TemplateCategory category) {
        return load(target, category, null);
    }

    private LetterData load(Target target, TemplateCategory category, LetterFacts.Address contactFallback) {
        if (target.count() != 1) {
            throw new FieldValidationException("leaseId", "OneRecipient");
        }
        LocalDate today = LocalDate.now(clock);
        boolean fits;
        Optional<LetterData> letter;
        if (target.leaseId() != null) {
            fits = category == TemplateCategory.TENANT || category == TemplateCategory.GENERAL
                    || category == TemplateCategory.PERMISSION || category == TemplateCategory.SALE
                    || category == TemplateCategory.DEPOSIT;
            letter = data.forLease(target.leaseId(), today);
        } else if (target.contactId() != null) {
            fits = category == TemplateCategory.CONTACT || category == TemplateCategory.GENERAL
                    || category == TemplateCategory.SALE_CONSENT;
            letter = data.forContact(target.contactId(), today, contactFallback);
        } else if (target.ticketId() != null) {
            fits = category == TemplateCategory.CONTRACTOR;
            letter = data.forTicket(target.ticketId(), today);
        } else {
            fits = category == TemplateCategory.RENT_INCREASE;
            letter = data.forIncrease(target.rentIncreaseId(), today);
        }
        if (!fits) {
            throw new ConflictException(ProblemCodes.TEMPLATE_CATEGORY,
                    "The template's category does not fit the recipient.");
        }
        return letter.orElseThrow(LetterService::notFound);
    }

    /** With {@code issueCodes} a portal access code placeholder creates real codes; the preview shows a sample. */
    private Rendered render(Draft draft, LetterData letter, TemplateCategory category, boolean issueCodes) {
        return render(draft, letter, category, issueCodes, Map.of());
    }

    private Rendered render(Draft draft, LetterData letter, TemplateCategory category, boolean issueCodes,
            Map<String, String> extra) {
        if (!TemplateRenderer.unknown(draft.subject(), category).isEmpty()) {
            throw new FieldValidationException("subject", "UnknownPlaceholder");
        }
        if (!TemplateRenderer.unknown(draft.body(), category).isEmpty()) {
            throw new FieldValidationException("body", "UnknownPlaceholder");
        }
        Map<String, String> values = new HashMap<>(letter.values());
        values.put("organization.name", data.sender().name());
        values.put("date.today", LetterFacts.date(LocalDate.now(clock)));
        values.put("recipient.name", String.join(", ", letter.recipient().addressLines().stream()
                .limit(Math.max(1, letter.recipient().addressLines().size() - 2)).toList()));
        values.put("recipient.salutation", letter.recipient().salutation());
        values.put("recipient.address", String.join("\n", letter.recipient().addressLines()));
        if (TemplateRenderer.placeholders(draft.subject()).contains(Placeholders.PORTAL_ACCESS_CODE)
                || TemplateRenderer.placeholders(draft.body()).contains(Placeholders.PORTAL_ACCESS_CODE)) {
            values.put(Placeholders.PORTAL_ACCESS_CODE, !issueCodes ? PortalAccessCodes.SAMPLE
                    : letter.leaseId() != null ? portalCodes.forLease(letter.leaseId())
                    : portalCodes.forContact(letter.contactId()));
        }
        values.put(Placeholders.PORTAL_URL, portalUrl);
        values.putAll(extra);
        return TemplateRenderer.render(draft.subject(), draft.body(), values);
    }

    /**
     * A letter to the tenants of a lease from a shipped template, written by the application (requirement 061): the
     * template of the tenants' language (else the German one), with extra placeholder values, by post, archived with
     * the lease and shared. Returns the ID of the archived document.
     */
    long writeGenerated(long leaseId, String templateCode,
            java.util.function.Function<Language, Map<String, String>> extraValues) {
        return writeGenerated(new Target(leaseId, null, null, null), TemplateCategory.PERMISSION, templateCode,
                extraValues);
    }

    /** A generated letter to a contact, e.g. the administrator's consent to a sale (requirement 063). */
    long writeGeneratedToContact(long contactId, String templateCode,
            java.util.function.Function<Language, Map<String, String>> extraValues) {
        return writeGenerated(new Target(null, contactId, null, null), TemplateCategory.CONTACT, templateCode,
                extraValues);
    }

    private long writeGenerated(Target target, TemplateCategory category, String templateCode,
            java.util.function.Function<Language, Map<String, String>> extraValues) {
        Language language = recipientLanguage(target, category).language();
        List<LetterTemplate> available = templates.list();
        LetterTemplate template = available.stream()
                .filter(t -> templateCode.equals(t.code()) && language.code().equals(t.language()))
                .findFirst()
                .or(() -> available.stream().filter(t -> templateCode.equals(t.code())).findFirst())
                .orElseThrow(() -> new IllegalStateException("No template " + templateCode));
        Language used = Language.of(template.language()).orElse(Language.DE);
        return DocumentLanguage.call(used, () -> {
            LetterData letter = load(target, template.category());
            Draft draft = new Draft(template.id(), template.subject(), template.body());
            Rendered rendered = render(draft, letter, template.category(), false, extraValues.apply(used));
            LocalDate today = LocalDate.now(clock);
            byte[] file = pdf.render(letter.recipient().addressLines(), today, rendered);
            long documentId = store(target, letter, fileName(today, rendered.subject()), file, rendered.subject());
            letters.insert(new NewLetter(template.id(), letter.leaseId(), letter.contactId(), null, null,
                    rendered.subject(), rendered.plainText(), Channel.POST, documentId, used.code(), null));
            return documentId;
        });
    }

    /** "Brief-2026-11-19-Terminankuendigung.pdf": the date and a plain version of the subject. */
    static String fileName(LocalDate date, String subject) {
        String plain = subject.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("Ä", "Ae")
                .replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss")
                .replaceAll("[^A-Za-z0-9]++", "-");
        plain = Strings.strip(plain, '-');
        if (plain.length() > 60) {
            plain = Strings.stripTrailing(plain.substring(0, 60), '-');
        }
        return "Brief-" + date + (plain.isEmpty() ? "" : "-" + plain) + ".pdf";
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
