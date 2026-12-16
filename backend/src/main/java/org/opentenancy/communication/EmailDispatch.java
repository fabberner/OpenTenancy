package org.opentenancy.communication;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.communication.EmailRepository.NewEmail;
import org.opentenancy.communication.LetterDataRepository.LetterData;
import org.opentenancy.communication.LetterDataRepository.Recipient;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.DocumentType;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Queues emails in the outbox (ADR-014) in the caller's transaction; the email job sends them. For other modules:
 * statements, dunning letters and protocols are sent to all current tenants of their lease (decision 62).
 */
@Component
public class EmailDispatch {

    private final EmailRepository emails;
    private final LetterDataRepository data;
    private final DocumentTemplates templates;
    private final MessageSource messages;
    private final Clock clock;

    EmailDispatch(EmailRepository emails, LetterDataRepository data, DocumentTemplates templates,
            MessageSource messages, Clock clock) {
        this.emails = emails;
        this.data = data;
        this.templates = templates;
        this.messages = messages;
        this.clock = clock;
    }

    /** The queued email; {@code withoutEmail} names tenants who get no email (they need the letter by post). */
    public record Queued(long emailId, int recipients, List<String> withoutEmail) {

        @Override
        public String toString() {
            return "Queued[emailId=" + emailId + ", recipients=" + recipients + ", redacted]";
        }
    }

    /**
     * Emails a document to the current tenants of the lease: salutation, the message, closing with the sender. Fails
     * with {@code NO_EMAIL_ADDRESS} if no tenant has an email address.
     */
    @Transactional
    public Queued toLease(EmailSource source, long sourceId, long leaseId, String subject, String message,
            List<Long> attachmentIds) {
        LetterData letter = data.forLease(leaseId, LocalDate.now(clock))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Recipient recipient = letter.recipient();
        RenderedEmail email = document(recipient, subject, message);
        return queue(source, sourceId, leaseId, null, recipient, email.subject(), email.text(), attachmentIds);
    }

    /**
     * Emails a document to a contact (e.g. an owner statement to the owner, requirement 023): salutation, the
     * message, closing with the sender. Fails with {@code NO_EMAIL_ADDRESS} if the contact has no email address.
     */
    @Transactional
    public Queued toContact(EmailSource source, long sourceId, long contactId, String subject, String message,
            List<Long> attachmentIds) {
        LetterData letter = data.forContact(contactId, LocalDate.now(clock))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Recipient recipient = letter.recipient();
        RenderedEmail email = document(recipient, subject, message);
        return queue(source, sourceId, null, contactId, recipient, email.subject(), email.text(), attachmentIds);
    }

    /**
     * Whether an email to the lease ({@code contact == false}) or the contact would reach anyone; lets callers that
     * send many emails in one transaction skip recipients without address instead of failing with
     * {@code NO_EMAIL_ADDRESS}.
     */
    @Transactional(readOnly = true)
    public boolean reachable(long id, boolean contact) {
        LocalDate today = LocalDate.now(clock);
        return (contact ? data.forContact(id, today) : data.forLease(id, today))
                .map(letter -> !letter.recipient().emails().isEmpty()).orElse(false);
    }

    /** Emails a message to a contact with a calendar invitation attached (requirement 177). */
    @Transactional
    public Queued toContactWithCalendar(EmailSource source, long sourceId, long contactId, String subject,
            String message, String calendar) {
        Queued queued = toContact(source, sourceId, contactId, subject, message, List.of());
        emails.setCalendar(queued.emailId(), calendar);
        return queued;
    }

    /** Emails a message to the tenants of a lease with a calendar invitation attached (requirement 177). */
    @Transactional
    public Queued toLeaseWithCalendar(EmailSource source, long sourceId, long leaseId, String subject,
            String message, String calendar) {
        Queued queued = toLease(source, sourceId, leaseId, subject, message, List.of());
        emails.setCalendar(queued.emailId(), calendar);
        return queued;
    }

    /**
     * Emails a complete text to one address that belongs to no contact, e.g. an invitation of a colleague
     * (requirement 022) rendered from its email template (requirement 056).
     */
    @Transactional
    public Queued toAddress(EmailSource source, long sourceId, String email, String subject, String text) {
        Recipient recipient = new Recipient(List.of(), "", List.of(email), List.of());
        return queue(source, sourceId, null, null, recipient, subject, text, List.of());
    }

    /** The accompanying text of a document email from the template EMAIL_DOCUMENT (requirement 056). */
    private RenderedEmail document(Recipient recipient, String subject, String message) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("subject", subject);
        variables.put("salutation", recipient.salutation());
        variables.put("message", message);
        variables.put("organization", data.sender().name());
        variables.put("text", Map.of("regards", messages.getMessage("email.regards", null, DocumentLanguage.locale())));
        return templates.email(DocumentType.EMAIL_DOCUMENT, variables, DocumentLanguage.locale());
    }

    /** Queues a complete text, e.g. a written letter. */
    Queued queue(EmailSource source, long sourceId, Long leaseId, Long contactId, Recipient recipient, String subject,
            String text, List<Long> attachmentIds) {
        if (recipient.emails().isEmpty()) {
            throw new ConflictException(ProblemCodes.NO_EMAIL_ADDRESS,
                    "None of the recipients has an email address. Send the letter by post.");
        }
        long id = emails.insert(new NewEmail(source, sourceId, leaseId, contactId, recipient.emails(), subject, text,
                attachmentIds));
        return new Queued(id, recipient.emails().size(), recipient.withoutEmail());
    }
}
