package org.opentenancy.communication;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import org.opentenancy.communication.EmailRepository.Email;
import org.opentenancy.communication.LetterDataRepository.Sender;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.Attachment;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.mail.MailPreparationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;

/**
 * Sends queued emails (ADR-014): plain text and simple HTML, documents as attachments, from the installation's
 * address with the organization's sender name and reply-to – or, when an administrator chose one, through the
 * organization's shared mailbox from its address (requirement 218, {@link SystemMailRoute}; not the emails of the
 * installation itself). Failed attempts are repeated for about a day (decision
 * 590, {@link EmailFailure}), then the email is FAILED. Errors are stored and logged without addresses or content.
 */
@Service
class EmailSender {

    private static final Logger LOG = LoggerFactory.getLogger(EmailSender.class);

    private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\\n\\s*\\n");

    private final EmailRepository emails;
    private final LetterDataRepository data;
    private final DocumentArchive documents;
    private final JavaMailSender mail;
    private final TransactionTemplate transactions;
    private final String from;
    private final Clock clock;
    private final SystemMailRoute route;

    EmailSender(EmailRepository emails, LetterDataRepository data, DocumentArchive documents, JavaMailSender mail,
            PlatformTransactionManager transactionManager, @Value("${app.mail.from}") String from, Clock clock,
            SystemMailRoute route) {
        this.route = route;
        this.emails = emails;
        this.data = data;
        this.documents = documents;
        this.mail = mail;
        this.transactions = new TransactionTemplate(transactionManager);
        this.from = from;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    List<Long> due(int limit) {
        return emails.dueIds(clock.instant(), limit);
    }

    /** What became of a due email: {@code NOT_SENT} is tried again, {@code GIVEN_UP} is not. */
    enum Result {
        SENT,
        NOT_DUE,
        NOT_SENT,
        GIVEN_UP
    }

    /**
     * {@code server} when the mail server did not take any email: not reachable or the login refused;
     * {@code mailboxId} when the email went (or should have gone) through the organization's shared mailbox.
     */
    record Attempt(Result result, Email email, boolean server, Long mailboxId) {

        Attempt(Result result, Email email, boolean server) {
            this(result, email, server, null);
        }
    }

    /**
     * Sends one due email. Reading the email and recording the result are separate transactions, so a failure while
     * reading attachments or sending cannot roll back the record of the attempt. The job runs on one instance at a
     * time (ShedLock).
     */
    Attempt send(long id) {
        Instant now = clock.instant();
        Email email = transactions.execute(status -> emails.findDue(id, now).orElse(null));
        if (email == null) {
            return new Attempt(Result.NOT_DUE, null, false);
        }
        // Emails of the installation concern no organization and always use the installation's server.
        Long mailboxId = email.source() == EmailSource.INSTALLATION ? null
                : route.sender().map(SystemMailRoute.Sender::mailboxId).orElse(null);
        try {
            Sender sender = transactions.execute(status -> data.sender());
            if (mailboxId == null || route.send((session, address) -> transactions.execute(
                    status -> message(email, sender, new MimeMessage(session), address))).isEmpty()) {
                MimeMessage message = transactions.execute(status -> message(email, sender,
                        mail.createMimeMessage(), from));
                mail.send(message);
            }
            transactions.executeWithoutResult(status -> emails.markSent(id, clock.instant()));
            return new Attempt(Result.SENT, email, false, mailboxId);
        } catch (RuntimeException e) {
            int attempt = email.attempts() + 1;
            Instant next = EmailFailure.retryAfter(attempt, e).map(now::plus).orElse(null);
            // The type only: messages of mail servers may quote the address (requirement 128).
            LOG.warn("Email {} attempt {} failed: {}{}", id, attempt, e.getClass().getSimpleName(),
                    next == null ? ", giving up" : "");
            transactions.executeWithoutResult(status -> emails.markAttemptFailed(id, EmailFailure.describe(e), next));
            return new Attempt(next == null ? Result.GIVEN_UP : Result.NOT_SENT, email, EmailFailure.server(e),
                    mailboxId);
        }
    }

    private MimeMessage message(Email email, Sender sender, MimeMessage message, String fromAddress) {
        try {
            return buildMessage(email, sender, message, fromAddress);
        } catch (MessagingException e) {
            throw new MailPreparationException(e);
        }
    }

    private MimeMessage buildMessage(Email email, Sender sender, MimeMessage message, String fromAddress)
            throws MessagingException {
        MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
        try {
            helper.setFrom(new InternetAddress(fromAddress, sender.name(), StandardCharsets.UTF_8.name()));
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        if (sender.replyTo() != null && !sender.replyTo().isBlank()) {
            helper.setReplyTo(sender.replyTo());
        }
        helper.setTo(email.recipients().toArray(String[]::new));
        helper.setSubject(email.subject());
        helper.setText(email.text(), html(email.text()));
        for (long documentId : email.attachmentIds()) {
            Attachment attachment = documents.attachment(documentId);
            helper.addAttachment(attachment.fileName(), new ByteArrayResource(attachment.content()),
                    attachment.mimeType());
        }
        // Requirement 177: an invitation calendar apps understand.
        emails.calendar(email.id()).ifPresent(calendar -> addCalendar(helper, calendar));
        return message;
    }

    private static void addCalendar(MimeMessageHelper helper, String calendar) {
        String method = calendar.contains("METHOD:CANCEL") ? "CANCEL" : "REQUEST";
        try {
            helper.addAttachment("invite.ics", new ByteArrayResource(calendar.getBytes(StandardCharsets.UTF_8)),
                    "text/calendar; charset=UTF-8; method=" + method);
        } catch (MessagingException e) {
            throw new MailPreparationException(e);
        }
    }

    /** The text as escaped HTML paragraphs with line breaks. */
    static String html(String text) {
        StringBuilder html = new StringBuilder("<html><body style=\"font-family: sans-serif\">");
        for (String paragraph : PARAGRAPH_BREAK.split(text.strip())) {
            html.append("<p>").append(HtmlUtils.htmlEscape(paragraph).replace("\n", "<br>")).append("</p>");
        }
        return html.append("</body></html>").toString();
    }
}
