package org.opentenancy.communication;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import org.opentenancy.shared.text.HtmlText;

/**
 * Reads an email saved as `.eml` file (requirement 093): subject, date, sender, recipients, the text and the
 * attachments. The text is the plain-text part, otherwise the HTML part converted to text; HTML is never rendered.
 * Nothing of the content is logged.
 */
final class EmlParser {

    /** Size of a `.eml` file at most, as any upload (application.yml). */
    static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final int MAX_TEXT = 10_000;
    private static final int MAX_ADDRESSES = 500;
    private static final int MAX_DEPTH = 10;

    private EmlParser() {
    }

    /** An attachment of the email; its content can contain personal data. */
    record Attachment(String fileName, String mimeType, byte[] content) {

        @Override
        public String toString() {
            return "Attachment[size=" + content.length + ", redacted]";
        }
    }

    /** The parts of the email that a note takes over. */
    record ParsedEmail(String subject, Instant sentAt, String fromName, String fromAddress, String to, String text,
            List<Attachment> attachments, String messageId) {

        @Override
        public String toString() {
            return "ParsedEmail[attachments=" + attachments.size() + ", redacted]";
        }
    }

    /** Thrown when the file is no readable email; the message names no content. */
    static final class UnreadableEmailException extends RuntimeException {

        UnreadableEmailException(Throwable cause) {
            super("The email could not be read", cause);
        }

        UnreadableEmailException() {
            super("The email could not be read");
        }
    }

    static ParsedEmail parse(byte[] eml) {
        if (eml.length == 0 || eml.length > MAX_BYTES) {
            throw new UnreadableEmailException();
        }
        try {
            MimeMessage message = new MimeMessage(Session.getInstance(new Properties()),
                    new ByteArrayInputStream(eml));
            Content content = new Content();
            collect(message, content, 0);
            String text = content.plain != null || content.html == null ? content.plain
                    : HtmlText.toText(content.html);
            // Without sender, subject and date it is no email (e.g. a renamed other file).
            if (message.getSubject() == null && message.getFrom() == null && message.getSentDate() == null) {
                throw new UnreadableEmailException();
            }
            InternetAddress from = firstInternet(message.getFrom());
            return new ParsedEmail(limit(message.getSubject(), 200),
                    message.getSentDate() == null ? null : message.getSentDate().toInstant(),
                    from == null ? null : limit(from.getPersonal(), 200),
                    from == null ? null : limit(from.getAddress(), 500),
                    limit(addresses(message.getRecipients(Message.RecipientType.TO)), 500),
                    text == null ? null : limit(text.strip(), MAX_TEXT),
                    List.copyOf(content.attachments), messageId(message));
        } catch (MessagingException | IOException e) {
            throw new UnreadableEmailException(e);
        }
    }

    /** The Message-ID header, at most 998 characters (RFC 5322 line length); null without one. */
    private static String messageId(MimeMessage message) throws MessagingException {
        String id = message.getMessageID();
        return id == null || id.isBlank() ? null : limit(id.strip(), 998);
    }

    private static final class Content {
        private String plain;
        private String html;
        private final List<Attachment> attachments = new ArrayList<>();
    }

    private static void collect(Part part, Content content, int depth) throws MessagingException, IOException {
        if (depth > MAX_DEPTH) {
            return;
        }
        String fileName = part.getFileName() == null ? null : MimeUtility.decodeText(part.getFileName());
        boolean attachment = Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())
                || fileName != null && !part.isMimeType("multipart/*");
        if (attachment) {
            content.attachments.add(new Attachment(fileName == null ? "attachment" : fileName,
                    baseType(part.getContentType()), bytes(part)));
            return;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart child = multipart.getBodyPart(i);
                collect(child, content, depth + 1);
            }
        } else if (part.isMimeType("message/rfc822") && part.getContent() instanceof Part nested) {
            collect(nested, content, depth + 1);
        } else if (part.isMimeType("text/plain") && content.plain == null) {
            content.plain = String.valueOf(part.getContent());
        } else if (part.isMimeType("text/html") && content.html == null) {
            content.html = String.valueOf(part.getContent());
        }
    }

    private static byte[] bytes(Part part) throws MessagingException, IOException {
        try (InputStream in = part.getInputStream()) {
            byte[] content = in.readNBytes(MAX_BYTES + 1);
            if (content.length > MAX_BYTES) {
                throw new UnreadableEmailException();
            }
            return content;
        }
    }

    private static String baseType(String contentType) {
        if (contentType == null) {
            return "application/octet-stream";
        }
        int semicolon = contentType.indexOf(';');
        return (semicolon < 0 ? contentType : contentType.substring(0, semicolon)).strip().toLowerCase(Locale.ROOT);
    }

    private static InternetAddress firstInternet(Address[] addresses) {
        if (addresses == null) {
            return null;
        }
        for (Address address : addresses) {
            if (address instanceof InternetAddress internet) {
                return internet;
            }
        }
        return null;
    }

    private static String addresses(Address[] addresses) {
        if (addresses == null || addresses.length == 0) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (Address address : addresses) {
            parts.add(address instanceof InternetAddress internet ? internet.toUnicodeString() : address.toString());
            if (parts.size() >= MAX_ADDRESSES) {
                break;
            }
        }
        return String.join(", ", parts);
    }

    private static String limit(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String stripped = value.strip();
        return stripped.length() > max ? stripped.substring(0, max) : stripped;
    }
}
