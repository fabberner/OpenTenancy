package org.opentenancy.communication;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.opentenancy.accounting.OnlineMandates;
import org.opentenancy.accounting.OnlineMandates.PendingMandate;
import org.opentenancy.communication.ConfirmationRepository.Answer;
import org.opentenancy.communication.ConfirmationRepository.Management;
import org.opentenancy.communication.ConfirmationRepository.Recipient;
import org.opentenancy.communication.ConfirmationRepository.Request;
import org.opentenancy.communication.ConfirmationRepository.Status;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.StoredFile;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.LinkTokens;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.RequestLimiter;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.tenancy.RentIncreaseConsents;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Confirmation by link (requirement 185, decisions 531–535, ADR-058): staff send a document of a lease or contact for
 * confirmation; each recipient opens a personal link (or the portal), reads it, types the name, ticks and optionally
 * signs – or declines with a reason. The confirmed PDF is the document with a proof page, filed with the lease or
 * contact; a consent to a rent increase and an online SEPA mandate take effect. Links are valid 14 days with a
 * reminder after 7; a changed document invalidates them.
 */
@Service
class ConfirmationService {

    static final Duration VALIDITY = Duration.ofDays(14);
    static final Duration REMINDER_AFTER = Duration.ofDays(7);
    static final int MAX_SIGNATURE_LENGTH = 400_000;
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Pattern SIGNATURE = Pattern.compile("data:image/png;base64,[A-Za-z0-9+/=]+");

    /** What staff send. */
    record SendCommand(ConfirmationKind kind, Long documentId, Long leaseId, Long contactId, Long subjectId,
            List<Long> recipientContactIds, String message) {
    }

    /** A request with its recipients and their links, for staff. */
    record StaffRequest(Request request, List<StaffRecipient> recipients) {
    }

    record StaffRecipient(Recipient recipient, String link) {
    }

    /** Why a link no longer allows an answer. */
    enum Closed {
        ANSWERED,
        EXPIRED,
        WITHDRAWN,
        CHANGED
    }

    /** What the recipient sees. */
    record PublicConfirmation(Request request, Recipient recipient, String statement, Management management,
            PendingMandate mandate, Closed closed) {

        boolean actionsAllowed() {
            return closed == null;
        }
    }

    /** The answer of the recipient. Personal data. */
    record Confirmation(String typedName, boolean accepted, String signature, String accountHolder, String iban) {

        @Override
        public String toString() {
            return "Confirmation[redacted]";
        }
    }

    /** Where the answer came from. */
    record Origin(String address, String userAgent) {
    }

    /** An open confirmation of a portal user. */
    record PortalConfirmation(Request request, Recipient recipient, String path) {
    }

    private final ConfirmationRepository confirmations;
    private final DocumentArchive documents;
    private final LinkTokens tokens;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final PdfRenderer pdf;
    private final RentIncreaseConsents rentIncreases;
    private final OnlineMandates mandates;
    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final Clock clock;
    private final String publicUrl;
    private final TransactionTemplate transactions;
    private final RequestLimiter reads;
    private final RequestLimiter writes;

    @SuppressWarnings("java:S107") // Confirmations touch documents, emails, PDFs, rent increases and mandates.
    ConfirmationService(ConfirmationRepository confirmations, DocumentArchive documents, LinkTokens tokens,
            EmailDispatch emails, CorrespondenceLanguages languages, MessageSource messages, PdfRenderer pdf,
            RentIncreaseConsents rentIncreases, OnlineMandates mandates, NotificationService notifications, StaffDirectory staff,
            Clock clock,
            @Value("${app.public-url}") String publicUrl, PlatformTransactionManager transactionManager) {
        this.confirmations = confirmations;
        this.documents = documents;
        this.tokens = tokens;
        this.emails = emails;
        this.languages = languages;
        this.messages = messages;
        this.pdf = pdf;
        this.rentIncreases = rentIncreases;
        this.mandates = mandates;
        this.notifications = notifications;
        this.staff = staff;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.transactions = new TransactionTemplate(transactionManager);
        this.reads = new RequestLimiter(600, Duration.ofMinutes(10), clock);
        this.writes = new RequestLimiter(60, Duration.ofHours(1), clock);
    }

    // Staff

    /**
     * Sends the document to each recipient with a personal link (decision 531). Documents only for users who may see
     * personal data need {@code maySeePersonalData}: the link shows the file.
     */
    StaffRequest send(SendCommand command, boolean maySeePersonalData) {
        return transactions.execute(status -> {
            Target target = target(command, maySeePersonalData);
            long requestId = confirmations.insertRequest(command.kind(), target.documentId(), target.hash(),
                    target.title(), command.leaseId(), command.contactId(), command.subjectId(),
                    blankToNull(command.message(), "message", 2000));
            List<StaffRecipient> recipients = new ArrayList<>();
            for (long contactId : target.recipients()) {
                LinkTokens.Token token = tokens.create();
                long recipientId = confirmations.insertRecipient(requestId, contactId, token.hash(),
                        token.encrypted(), clock.instant());
                if (emails.reachable(contactId, true)) {
                    email(recipientId, contactId, "request", target.title(), link(token.value()), command.message());
                    confirmations.markEmailed(recipientId);
                }
            }
            for (Recipient r : confirmations.recipients(List.of(requestId))) {
                recipients.add(new StaffRecipient(r, tokens.decrypt(r.tokenSecret()).map(this::link).orElse(null)));
            }
            return new StaffRequest(confirmations.request(requestId).orElseThrow(), recipients);
        });
    }

    /** The requests of a lease or contact with their recipients, newest first. */
    List<StaffRequest> list(Long leaseId, Long contactId) {
        return transactions.execute(status -> {
            List<Request> requests = confirmations.requests(leaseId, contactId);
            if (requests.isEmpty()) {
                return List.of();
            }
            Map<Long, List<StaffRecipient>> byRequest = new HashMap<>();
            for (Recipient r : confirmations.recipients(requests.stream().map(Request::id).toList())) {
                String link = r.status().open() && !expired(r)
                        ? tokens.decrypt(r.tokenSecret()).map(this::link).orElse(null) : null;
                byRequest.computeIfAbsent(r.requestId(), id -> new ArrayList<>()).add(new StaffRecipient(r, link));
            }
            return requests.stream().map(q -> new StaffRequest(q, byRequest.getOrDefault(q.id(), List.of())))
                    .toList();
        });
    }

    /** Staff withdraw a request: open links stop working (decision 534). */
    Request withdraw(long requestId) {
        return transactions.execute(status -> {
            Request request = confirmations.request(requestId).orElseThrow(ConfirmationService::notFound);
            confirmations.withdraw(requestId, clock.instant());
            return request;
        });
    }

    /** A new link for one recipient, sent again; the old link stops working and the 14 days start again. */
    Request resend(long recipientId) {
        return transactions.execute(status -> {
            Recipient recipient = confirmations.recipient(recipientId).orElseThrow(ConfirmationService::notFound);
            Request request = confirmations.request(recipient.requestId()).orElseThrow();
            if (recipient.status() == Status.CONFIRMED) {
                throw new FieldValidationException("status", "Confirmed");
            }
            if (request.withdrawnAt() != null) {
                throw new FieldValidationException("status", "Withdrawn");
            }
            if (request.kind() != ConfirmationKind.SEPA_MANDATE) {
                // Requests sent before lease contracts were refused (requirement 185, decision 628).
                requireNoLeaseContract(request.documentId());
            }
            if (!ConfirmationProof.sha256(documents.readGenerated(request.documentId()))
                    .equals(request.documentHash())) {
                throw new FieldValidationException("documentId", "Changed");
            }
            LinkTokens.Token token = tokens.create();
            confirmations.renew(recipientId, token.hash(), token.encrypted(), clock.instant());
            if (emails.reachable(recipient.contactId(), true)) {
                email(recipientId, recipient.contactId(), "request", request.title(), link(token.value()),
                        request.message());
                confirmations.markEmailed(recipientId);
            }
            return request;
        });
    }

    // Reminders and expiry (decision 534)

    /** Reminds open recipients after 7 days and expires them after 14; returns how many. Runs inside one organization. */
    int remindAndExpire() {
        return transactions.execute(status -> {
            int done = 0;
            Instant now = clock.instant();
            Set<Long> expired = new LinkedHashSet<>();
            for (Recipient r : confirmations.openSentBefore(now.minus(VALIDITY), false)) {
                confirmations.close(r.id(), Status.EXPIRED);
                expired.add(r.requestId());
                done++;
            }
            expired.forEach(this::tellSender);
            for (Recipient r : confirmations.openSentBefore(now.minus(REMINDER_AFTER), true)) {
                Request request = confirmations.request(r.requestId()).orElseThrow();
                if (r.emailed()) {
                    tokens.decrypt(r.tokenSecret()).ifPresent(token -> email(r.id(), r.contactId(), "reminder",
                            request.title(), link(token), null));
                }
                confirmations.markReminded(r.id(), now);
                done++;
            }
            return done;
        });
    }

    /** Whoever sent the request learns that it expired (requirement 211, decision 598). */
    private void tellSender(long requestId) {
        Request request = confirmations.request(requestId).orElseThrow();
        Long propertyId = request.leaseId() == null ? null
                : confirmations.propertyOfLease(request.leaseId()).orElse(null);
        List<Long> recipients = confirmations.sender(requestId).filter(user -> staff.active(user).isPresent())
                .map(List::of).orElseGet(() -> notifications.responsibleOr(propertyId, Permission.TASK_WRITE));
        boolean lease = request.leaseId() != null;
        notifications.notify(NotificationKind.CONFIRMATION_EXPIRED, lease ? "lease" : "contact",
                lease ? request.leaseId() : request.contactId(), Map.of("number", request.title()), recipients);
    }

    // Portal

    /** The open confirmations of the portal user's contact, with the path of their page. */
    List<PortalConfirmation> openOfContact(long contactId) {
        return transactions.execute(status -> confirmations.openOfContact(contactId).stream()
                .filter(r -> !expired(r))
                .flatMap(r -> tokens.decrypt(r.tokenSecret()).map(token -> new PortalConfirmation(
                        confirmations.request(r.requestId()).orElseThrow(), r, "/confirm/" + token)).stream())
                .toList());
    }

    // Recipient

    /** The confirmation of a link; marks it opened. Empty for unknown links. */
    Optional<PublicConfirmation> view(String token, String address) {
        return inLink(token, address, false, recipient -> {
            PublicConfirmation view = publicView(recipient);
            if (view.actionsAllowed() && recipient.status() == Status.SENT) {
                confirmations.markOpened(recipient.id(), clock.instant());
                return publicView(confirmations.recipient(recipient.id()).orElseThrow());
            }
            return view;
        });
    }

    /** The document to confirm, while the link is open or after the answer. */
    Optional<DocumentArchive.Attachment> document(String token, String address) {
        return inLink(token, address, false, recipient -> {
            Request request = confirmations.request(recipient.requestId()).orElseThrow();
            Closed closed = closed(request, recipient);
            return closed == null || closed == Closed.ANSWERED ? documents.attachment(request.documentId()) : null;
        });
    }

    /** Confirms: the proof page is appended, the PDF filed, and the consequences take effect (decision 533). */
    void confirm(String token, Confirmation answer, Origin origin) {
        String name = required(answer.typedName(), "typedName", 200);
        if (!answer.accepted()) {
            throw new FieldValidationException("accepted", "AssertTrue");
        }
        String signature = answer.signature() == null || answer.signature().isBlank() ? null : answer.signature();
        if (signature != null && (signature.length() > MAX_SIGNATURE_LENGTH
                || !SIGNATURE.matcher(signature).matches())) {
            throw new FieldValidationException("signature", "Signature");
        }
        act(token, origin, view -> {
            Request request = view.request();
            String iban = null;
            String holder = null;
            if (request.kind() == ConfirmationKind.SEPA_MANDATE) {
                holder = required(answer.accountHolder(), "accountHolder", 70);
                iban = OnlineMandates.validIban(answer.iban());
            }
            Instant now = clock.instant();
            Answer proof = new Answer(name, view.statement(), ConfirmationProof.ipPrefix(origin.address()),
                    ConfirmationProof.truncate(origin.userAgent(), 400), signature, now);
            byte[] original = documents.readGenerated(request.documentId());
            byte[] confirmed = PdfRenderer.merge(List.of(original, proofPage(view, proof, holder, iban)));
            Locale organization = DocumentLanguage.call(languages.organization(), DocumentLanguage::locale);
            String fileName = text(organization, "confirmation.fileName", fileSafe(request.title())) + ".pdf";
            String description = text(organization, "confirmation.document", request.title(),
                    view.recipient().contactName());
            long result = request.leaseId() != null
                    ? documents.storeForLease(request.leaseId(), fileName, confirmed, DocumentCategory.CONFIRMATION,
                            description, true)
                    : documents.storeForContact(request.contactId(), fileName, confirmed,
                            DocumentCategory.CONFIRMATION, description, true);
            if (!confirmations.confirm(view.recipient().id(), proof, result)) {
                throw notFound();
            }
            LocalDate today = LocalDate.ofInstant(now, BERLIN);
            if (request.kind() == ConfirmationKind.RENT_INCREASE && allConfirmed(request.id())) {
                rentIncreases.consent(request.leaseId(), request.subjectId(), today);
            } else if (request.kind() == ConfirmationKind.SEPA_MANDATE) {
                mandates.sign(request.subjectId(), holder, iban, today, result);
            }
        });
    }

    /** Declines with a reason (decision 534). */
    void decline(String token, String reason, Origin origin) {
        String text = required(reason, "reason", 1000);
        act(token, origin, view -> confirmations.decline(view.recipient().id(), text, clock.instant(),
                ConfirmationProof.ipPrefix(origin.address()), ConfirmationProof.truncate(origin.userAgent(), 400)));
    }

    // Internals

    private record Target(long documentId, String hash, String title, List<Long> recipients) {
    }

    /** Checks kind, document and recipients of a new request. */
    private Target target(SendCommand command, boolean maySeePersonalData) {
        if ((command.leaseId() == null) == (command.contactId() == null)) {
            throw new FieldValidationException("leaseId", "LeaseOrContact");
        }
        ConfirmationKind kind = command.kind();
        boolean lease = command.leaseId() != null;
        if (!lease && kind != ConfirmationKind.KEY_RECEIPT && kind != ConfirmationKind.DOCUMENT) {
            throw new FieldValidationException("kind", "LeaseOnly");
        }
        if (lease) {
            confirmations.propertyOfLease(command.leaseId()).orElseThrow(ConfirmationService::notFound);
        } else if (!confirmations.contactExists(command.contactId())) {
            throw notFound();
        }
        List<Long> recipients = recipients(command);
        long documentId;
        String title;
        if (kind == ConfirmationKind.SEPA_MANDATE) {
            if (recipients.size() != 1) {
                throw new FieldValidationException("recipientContactIds", "OneRecipient");
            }
            PendingMandate mandate = command.subjectId() == null ? null
                    : mandates.pending(command.leaseId(), command.subjectId()).orElse(null);
            if (mandate == null) {
                throw new FieldValidationException("subjectId", "PendingMandate");
            }
            title = DocumentLanguage.call(languages.forContact(recipients.getFirst()), () -> text(
                    DocumentLanguage.locale(), "confirmation.mandateTitle", mandate.reference()));
            documentId = documents.storeForLease(command.leaseId(), "SEPA-Mandat-" + mandate.reference() + ".pdf",
                    mandates.form(mandate.id()), DocumentCategory.CONTRACT, title);
        } else {
            if (command.documentId() == null) {
                throw new FieldValidationException("documentId", "NotNull");
            }
            documentId = command.documentId();
            StoredFile file = documents.describe(documentId);
            if (file.restricted() && !maySeePersonalData) {
                throw notFound();
            }
            if (!"application/pdf".equals(file.mimeType())) {
                throw new FieldValidationException("documentId", "Pdf");
            }
            if (!belongs(command, file)) {
                throw new FieldValidationException("documentId", "NotOfRecord");
            }
            requireNoLeaseContract(documentId);
            if (kind == ConfirmationKind.RENT_INCREASE && (command.subjectId() == null
                    || rentIncreases.awaiting(command.leaseId(), command.subjectId()).isEmpty())) {
                throw new FieldValidationException("subjectId", "AwaitingConsent");
            }
            title = ConfirmationProof.truncate(stripExtension(file.fileName()), 300);
        }
        String hash = ConfirmationProof.sha256(documents.readGenerated(documentId));
        return new Target(documentId, hash, title, recipients);
    }

    /** A lease contract needs the written form (§ 550 BGB) and is not offered for confirmation (decision 628). */
    private void requireNoLeaseContract(long documentId) {
        if (confirmations.leaseContractDocument(documentId)) {
            throw new FieldValidationException("documentId", "LeaseContract");
        }
    }

    /** The document belongs to the lease or contact; house rules may be the property's. */
    private boolean belongs(SendCommand command, StoredFile file) {
        if (command.leaseId() != null) {
            if (command.leaseId().equals(file.leaseId())) {
                return true;
            }
            return command.kind() == ConfirmationKind.HOUSE_RULES && file.leaseId() == null
                    && file.contactId() == null && file.propertyId() != null
                    && file.propertyId().equals(confirmations.propertyOfLease(command.leaseId()).orElse(null));
        }
        return command.contactId().equals(file.contactId());
    }

    private List<Long> recipients(SendCommand command) {
        Set<Long> ids = new LinkedHashSet<>(command.recipientContactIds() == null ? List.of()
                : command.recipientContactIds());
        if (ids.isEmpty() || ids.size() > 10) {
            throw new FieldValidationException("recipientContactIds", "Size");
        }
        List<Long> allowed = command.leaseId() != null ? confirmations.partiesOfLease(command.leaseId())
                : List.of(command.contactId());
        if (!allowed.containsAll(ids)) {
            throw new FieldValidationException("recipientContactIds", "NotOfRecord");
        }
        return List.copyOf(ids);
    }

    private boolean allConfirmed(long requestId) {
        return confirmations.recipients(List.of(requestId)).stream().allMatch(r -> r.status() == Status.CONFIRMED);
    }

    private PublicConfirmation publicView(Recipient recipient) {
        Request request = confirmations.request(recipient.requestId()).orElseThrow();
        Closed closed = closed(request, recipient);
        PendingMandate mandate = request.kind() == ConfirmationKind.SEPA_MANDATE && closed == null
                ? mandates.pending(request.leaseId(), request.subjectId()).orElse(null) : null;
        if (request.kind() == ConfirmationKind.SEPA_MANDATE && closed == null && mandate == null) {
            closed = Closed.WITHDRAWN;
        }
        if (request.kind() == ConfirmationKind.RENT_INCREASE && closed == null
                && rentIncreases.awaiting(request.leaseId(), request.subjectId()).isEmpty()) {
            closed = Closed.WITHDRAWN;
        }
        String statement = DocumentLanguage.call(languages.forContact(recipient.contactId()),
                () -> statement(request));
        return new PublicConfirmation(request, recipient, statement, confirmations.management(), mandate, closed);
    }

    private Closed closed(Request request, Recipient recipient) {
        if (recipient.status() == Status.CONFIRMED || recipient.status() == Status.DECLINED) {
            return Closed.ANSWERED;
        }
        if (recipient.status() == Status.WITHDRAWN || request.withdrawnAt() != null) {
            return Closed.WITHDRAWN;
        }
        if (recipient.status() == Status.EXPIRED || expired(recipient)) {
            return Closed.EXPIRED;
        }
        if (!ConfirmationProof.sha256(documents.readGenerated(request.documentId())).equals(request.documentHash())) {
            return Closed.CHANGED;
        }
        return null;
    }

    private boolean expired(Recipient recipient) {
        return recipient.sentAt().plus(VALIDITY).isBefore(clock.instant());
    }

    /** The text the recipient confirms, in the recipient's language. */
    private String statement(Request request) {
        Locale locale = DocumentLanguage.locale();
        LetterFormat format = DocumentLanguage.format();
        return switch (request.kind()) {
            case RENT_INCREASE -> rentIncreases.awaiting(request.leaseId(), request.subjectId())
                    .map(i -> text(locale, "confirmation.statement.RENT_INCREASE", format.money(i.newBaseRent()),
                            format.date(i.effectiveDate())))
                    .orElseGet(() -> text(locale, "confirmation.statement.RENT_INCREASE_CLOSED"));
            case SEPA_MANDATE -> text(locale, "confirmation.statement.SEPA_MANDATE",
                    confirmations.management().name());
            default -> text(locale, "confirmation.statement." + request.kind().name(), request.title());
        };
    }

    /** The proof page (decision 533), in the language of the organization. */
    private byte[] proofPage(PublicConfirmation view, Answer answer, String holder, String iban) {
        Request request = view.request();
        return DocumentLanguage.call(languages.organization(), () -> {
            Locale locale = DocumentLanguage.locale();
            Map<String, String> rows = new LinkedHashMap<>();
            rows.put(text(locale, "confirmation.proof.kind"), text(locale, "confirmation.kind." + request.kind()));
            rows.put(text(locale, "confirmation.proof.document"), request.title());
            rows.put(text(locale, "confirmation.proof.hash"), request.documentHash());
            rows.put(text(locale, "confirmation.proof.recipient"), view.recipient().contactName());
            rows.put(text(locale, "confirmation.proof.typedName"), answer.typedName());
            rows.put(text(locale, "confirmation.proof.time"), DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
                    .format(answer.answeredAt().atZone(BERLIN)) + " (Europe/Berlin)");
            rows.put(text(locale, "confirmation.proof.sent"), DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                    .format(view.recipient().sentAt().atZone(BERLIN)));
            rows.put(text(locale, "confirmation.proof.address"),
                    answer.ipPrefix() == null ? "–" : answer.ipPrefix());
            String device = ConfirmationProof.device(answer.userAgent());
            rows.put(text(locale, "confirmation.proof.device"), device == null ? "–" : device);
            if (holder != null) {
                rows.put(text(locale, "confirmation.proof.accountHolder"), holder);
                rows.put(text(locale, "confirmation.proof.iban"), iban.replaceAll("(.{4})(?!$)", "$1 "));
            }
            rows.put(text(locale, "confirmation.proof.link"), "C-" + view.recipient().id());
            Map<String, Object> data = new HashMap<>();
            data.put("title", text(locale, "confirmation.proof.title"));
            data.put("organization", view.management().name());
            data.put("rows", rows);
            data.put("statementLabel", text(locale, "confirmation.proof.statement"));
            data.put("statement", answer.statement());
            data.put("signatureLabel", text(locale, "confirmation.proof.signature"));
            data.put("signature", answer.signature());
            data.put("note", text(locale, "confirmation.proof.note"));
            return pdf.render("confirmation-proof", data, locale);
        });
    }

    private interface Action {
        void run(PublicConfirmation view);
    }

    private void act(String token, Origin origin, Action action) {
        Optional<Boolean> done = inLink(token, origin.address(), true, recipient -> {
            PublicConfirmation view = publicView(recipient);
            if (!view.actionsAllowed()) {
                throw new ConflictException(ProblemCodes.CONFIRMATION_CLOSED, "The confirmation is no longer open.");
            }
            action.run(view);
            return true;
        });
        if (done.isEmpty()) {
            throw notFound();
        }
    }

    /** Resolves the link and runs the work inside its organization; empty for unknown links. */
    private <T> Optional<T> inLink(String token, String address, boolean write, Function<Recipient, T> work) {
        if (!(write ? writes : reads).allow((write ? "confirm-write:" : "confirm:")
                + RequestLimiter.network(address))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        if (!LinkTokens.wellFormed(token)) {
            return Optional.empty();
        }
        return confirmations.byToken(LinkTokens.hash(token)).flatMap(owner ->
                TenantContext.callWithTenant(owner.tenantId(), () -> transactions.execute(status ->
                        confirmations.recipient(owner.recipientId()).map(work))));
    }

    private void email(long recipientId, long contactId, String kind, String title, String link, String note) {
        DocumentLanguage.run(languages.forContact(contactId), () -> {
            Locale locale = DocumentLanguage.locale();
            String until = DateTimeFormatter.ofPattern("dd.MM.yyyy")
                    .format(clock.instant().plus(kind.equals("reminder") ? VALIDITY.minus(REMINDER_AFTER) : VALIDITY)
                            .atZone(BERLIN));
            String message = text(locale, "confirmation.email." + kind + ".message", title, link, until);
            if (note != null && !note.isBlank()) {
                message = note.strip() + "\n\n" + message;
            }
            emails.toContact(EmailSource.CONFIRMATION, recipientId, contactId,
                    text(locale, "confirmation.email." + kind + ".subject", title), message, List.of());
        });
    }

    private String link(String token) {
        return publicUrl + "/confirm/" + token;
    }

    private static String fileSafe(String title) {
        String base = title.replaceAll("[\\\\/:*?\"<>|]", "_");
        return base.length() > 80 ? base.substring(0, 80) : base;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String blankToNull(String value, String field, int max) {
        return value == null || value.isBlank() ? null : required(value, field, max);
    }

    private static String required(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            throw new FieldValidationException(field, "NotBlank");
        }
        String text = value.strip();
        if (text.length() > max) {
            throw new FieldValidationException(field, "Size");
        }
        return text;
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
