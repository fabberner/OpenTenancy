package org.opentenancy.mail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.communication.Correspondence;
import org.opentenancy.communication.Correspondence.Place;
import org.opentenancy.communication.Correspondence.SentEmail;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.mail.MailConnector.Credentials;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import org.opentenancy.organization.CurrentUser;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import jakarta.activation.DataHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Sends letters, documents and replies through a mailbox (requirement 160, decision 418): SMTP of the mailbox, a copy in
 * its sent folder, and the email kept as outgoing correspondence at the places of the documents. Nothing is kept when
 * sending fails.
 */
@Service
@Transactional
class MailSendService {

    /** All attachments together at most (requirement 160). */
    static final long MAX_ATTACHMENT_BYTES = 20L * 1024 * 1024;

    private static final Logger LOG = LoggerFactory.getLogger(MailSendService.class);

    private final MailboxService mailboxes;
    private final MailConnector connector;
    private final DocumentArchive documents;
    private final Correspondence correspondence;
    private final Clock clock;

    MailSendService(MailboxService mailboxes, MailConnector connector, DocumentArchive documents,
            Correspondence correspondence, Clock clock) {
        this.mailboxes = mailboxes;
        this.connector = connector;
        this.documents = documents;
        this.correspondence = correspondence;
        this.clock = clock;
    }

    /** Attachments of an email of the same mailbox sent along (requirement 218). */
    record Forward(String folder, long uid, List<Integer> attachments) {
    }

    /** What to send; addresses and texts are personal data. */
    record Outgoing(List<String> to, List<String> cc, String subject, String text, List<Long> documentIds,
            List<Place> places, String inReplyTo, Forward forward) {

        @Override
        public String toString() {
            return "Outgoing[documents=" + documentIds.size() + ", redacted]";
        }
    }

    /** The result: the note of the correspondence, or null when no place was known. */
    record Sent(Long noteId) {
    }

    Sent send(CurrentUser user, long mailboxId, Outgoing outgoing) {
        Mailbox mailbox = mailboxes.readable(user, mailboxId);
        List<Attachment> attachments = attachments(outgoing.documentIds());
        Credentials credentials = MailboxService.run(() -> mailboxes.credentials(mailbox));
        if (outgoing.forward() != null && !outgoing.forward().attachments().isEmpty()) {
            attachments.addAll(forwarded(mailbox, credentials, outgoing.forward()));
            requireSize(attachments, "forward");
        }
        MimeMessage message = MailboxService.run(() -> connector.send(mailbox, credentials,
                session -> build(new MimeMessage(session), mailbox, outgoing, attachments)));
        try {
            MailboxService.run(() -> {
                connector.appendSent(mailbox, credentials, message);
                return null;
            });
        } catch (RuntimeException e) {
            // The email is sent; a missing copy in the sent folder does not undo that.
            LOG.warn("Mailbox {}: the sent email could not be put into the sent folder ({})", mailboxId,
                    e.getClass().getSimpleName());
        }
        SentEmail sent = new SentEmail(mailbox.address(), String.join(", ", outgoing.to()), outgoing.subject(),
                outgoing.text(), clock.instant(), bytes(message));
        return new Sent(correspondence.keepSent(sent, outgoing.places(), outgoing.to()));
    }

    private List<Attachment> attachments(List<Long> documentIds) {
        List<Attachment> result = new ArrayList<>();
        for (long id : documentIds) {
            result.add(documents.attachment(id));
            requireSize(result, "documentIds");
        }
        return result;
    }

    /** The attachments of the forwarded email; 404 {@code MAIL_MESSAGE_GONE} when it is no longer there. */
    private List<Attachment> forwarded(Mailbox mailbox, Credentials credentials, Forward forward) {
        try {
            return connector.files(mailbox, credentials, forward.folder(), forward.uid(), forward.attachments())
                    .stream().map(f -> new Attachment(f.fileName(), f.contentType(), f.content())).toList();
        } catch (MailConnector.MailProblem e) {
            if (e.kind() == MailConnector.MailProblem.Kind.NOT_FOUND) {
                ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                        "The email to forward is no longer in its folder.");
                problem.setProperty("code", ProblemCodes.MAIL_MESSAGE_GONE);
                throw new ErrorResponseException(HttpStatus.NOT_FOUND, problem, e);
            }
            return MailboxService.run(() -> {
                throw e;
            });
        }
    }

    /** All attachments together at most {@link #MAX_ATTACHMENT_BYTES}. */
    static void requireSize(List<Attachment> attachments, String field) {
        long total = attachments.stream().mapToLong(a -> a.content().length).sum();
        if (total > MAX_ATTACHMENT_BYTES) {
            throw new FieldValidationException(field, "AttachmentsTooLarge");
        }
    }

    private static MimeMessage build(MimeMessage message, Mailbox mailbox, Outgoing outgoing,
            List<Attachment> attachments) throws MessagingException {
        message.setFrom(mailbox.displayName() == null ? new InternetAddress(mailbox.address())
                : address(mailbox.address(), mailbox.displayName()));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(String.join(",", outgoing.to())));
        if (!outgoing.cc().isEmpty()) {
            message.setRecipients(Message.RecipientType.CC, InternetAddress.parse(String.join(",", outgoing.cc())));
        }
        message.setSubject(outgoing.subject(), StandardCharsets.UTF_8.name());
        if (outgoing.inReplyTo() != null && !outgoing.inReplyTo().isBlank()) {
            message.setHeader("In-Reply-To", outgoing.inReplyTo());
            message.setHeader("References", outgoing.inReplyTo());
        }
        MimeMultipart multipart = new MimeMultipart();
        MimeBodyPart text = new MimeBodyPart();
        text.setText(outgoing.text() == null ? "" : outgoing.text(), StandardCharsets.UTF_8.name());
        multipart.addBodyPart(text);
        for (Attachment attachment : attachments) {
            MimeBodyPart part = new MimeBodyPart();
            part.setDataHandler(new DataHandler(new ByteArrayDataSource(attachment.content(), attachment.mimeType())));
            part.setFileName(attachment.fileName());
            part.setDisposition(Part.ATTACHMENT);
            multipart.addBodyPart(part);
        }
        message.setContent(multipart);
        return message;
    }

    private static InternetAddress address(String address, String name) throws MessagingException {
        try {
            return new InternetAddress(address, name, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException _) {
            return new InternetAddress(address);
        }
    }

    private static byte[] bytes(MimeMessage message) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            message.writeTo(out);
            return out.toByteArray();
        } catch (IOException | MessagingException e) {
            throw new IllegalStateException("The sent email could not be written", e);
        }
    }
}
