package org.opentenancy.mail;

import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Predicate;

import org.opentenancy.documents.EInvoiceFiles;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import org.opentenancy.mail.MailboxRepository.Security;
import org.opentenancy.shared.http.ResponseLimit;
import org.opentenancy.shared.security.OutboundAddresses;
import org.opentenancy.shared.text.HtmlText;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.eclipse.angus.mail.imap.IMAPStore;
import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.BodyPart;
import jakarta.mail.FetchProfile;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.internet.ParseException;
import jakarta.mail.search.FromStringTerm;
import jakarta.mail.search.OrTerm;
import jakarta.mail.search.SubjectTerm;
import org.springframework.stereotype.Component;

/**
 * IMAP and SMTP access of a mailbox (requirement 158, ADR-049): every call opens a short connection, does its work
 * and closes it; nothing is cached or stored. Problems become {@link MailProblem}s with a class, never with the
 * server's text (it may contain the address).
 */
@Component
class MailConnector {

    private static final String TIMEOUT = "15000";
    /** A message or attachment that is read at most; mail servers accept less. */
    private static final long MAX_MESSAGE_BYTES = 100L * 1024 * 1024;
    /** The part of a text that is shown at most. */
    private static final int MAX_TEXT_BYTES = 2 * 1024 * 1024;
    /** Attachments read to detect e-invoices (requirement 182). */
    private static final int E_INVOICE_MAX_BYTES = 10 * 1024 * 1024;

    private final OutboundAddresses outbound;

    MailConnector(OutboundAddresses outbound) {
        this.outbound = outbound;
    }

    /** How to sign in: the user name and either a password or an OAuth access token (XOAUTH2). */
    record Credentials(String username, String secret, boolean oauth) {

        @Override
        public String toString() {
            return "Credentials[redacted]";
        }
    }

    /** A message in a list: no text, only what the list shows. */
    record Summary(long uid, String from, String fromAddress, String subject, Instant date, boolean seen,
            boolean attachments, boolean takenOver) {
    }

    /** The IMAP keyword of messages taken into the correspondence (requirement 159). */
    static final String TAKEN_OVER = "OpenTenancy";

    /** A page of messages, newest first. */
    record Page(List<Summary> items, int total) {
    }

    /** An attachment; {@code eInvoice} when it is an XRechnung or ZUGFeRD invoice (requirement 182). */
    record Attachment(int index, String fileName, String contentType, int size, boolean eInvoice) {
    }

    /** A message with its text (HTML reduced to text) and attachments. */
    record Content(long uid, String from, String fromAddress, List<String> to, List<String> cc, String subject,
            Instant date, String text, List<Attachment> attachments, String messageId, boolean takenOver) {

        @Override
        public String toString() {
            return "Content[uid=" + uid + ", redacted]";
        }
    }

    /** What went wrong, for the user: the class of the problem only. */
    static final class MailProblem extends RuntimeException {

        enum Kind {
            AUTHENTICATION,
            CONNECTION,
            NOT_FOUND,
            /** The server knows neither MOVE nor UIDPLUS (requirement 218). */
            MOVE_UNSUPPORTED,
            OTHER
        }

        private final Kind kind;

        MailProblem(Kind kind, Throwable cause) {
            super(kind.name(), cause);
            this.kind = kind;
        }

        Kind kind() {
            return kind;
        }
    }

    @FunctionalInterface
    private interface FolderWork<T> {
        T run(Folder folder) throws MessagingException, IOException;
    }

    /** Signs in to IMAP and SMTP. */
    void check(Mailbox mailbox, Credentials credentials) {
        withStore(mailbox, credentials, store -> {
            store.getDefaultFolder();
            return null;
        });
        try {
            Session session = smtpSession(mailbox, credentials);
            try (Transport transport = session.getTransport()) {
                reachable(mailbox.smtpHost());
                transport.connect(mailbox.smtpHost(), mailbox.smtpPort(), credentials.username(),
                        credentials.secret());
            }
        } catch (MessagingException e) {
            throw problem(e);
        }
    }

    /** A server saved before requirement 188, or one that resolves differently now (decision 548). */
    private void reachable(String host) {
        if (!outbound.allowed(host)) {
            throw new MailProblem(MailProblem.Kind.CONNECTION, null);
        }
    }

    /** The folders that hold messages, the inbox first. */
    List<String> folders(Mailbox mailbox, Credentials credentials) {
        return withStore(mailbox, credentials, store -> {
            List<String> names = new ArrayList<>();
            for (Folder folder : store.getDefaultFolder().list("*")) {
                if ((folder.getType() & Folder.HOLDS_MESSAGES) != 0) {
                    names.add(folder.getFullName());
                }
            }
            names.sort(Comparator.comparing((String n) -> !n.equalsIgnoreCase("INBOX")).thenComparing(n -> n));
            return names;
        });
    }

    /** A page of a folder, newest first; with a search over sender and subject. */
    Page messages(Mailbox mailbox, Credentials credentials, String folderName, int page, int size, String search) {
        return withFolder(mailbox, credentials, folderName, Folder.READ_ONLY, folder -> {
            Message[] all = search == null || search.isBlank() ? folder.getMessages()
                    : folder.search(new OrTerm(new SubjectTerm(search), new FromStringTerm(search)));
            int total = all.length;
            int end = Math.max(0, total - page * size);
            int start = Math.max(0, end - size);
            Message[] slice = Arrays.copyOfRange(all, start, end);
            FetchProfile profile = new FetchProfile();
            profile.add(FetchProfile.Item.ENVELOPE);
            profile.add(FetchProfile.Item.FLAGS);
            profile.add(FetchProfile.Item.CONTENT_INFO);
            profile.add(UIDFolder.FetchProfileItem.UID);
            folder.fetch(slice, profile);
            List<Summary> items = new ArrayList<>();
            UIDFolder uids = (UIDFolder) folder;
            for (int i = slice.length - 1; i >= 0; i--) {
                Message m = slice[i];
                Address[] from = m.getFrom();
                items.add(new Summary(uids.getUID(m), name(from), address(from), decode(m.getSubject()),
                        date(m), m.isSet(Flags.Flag.SEEN), m.isMimeType("multipart/mixed"),
                        m.getFlags().contains(TAKEN_OVER)));
            }
            return new Page(items, total);
        });
    }

    /** One message; reading it marks it as seen. */
    Content message(Mailbox mailbox, Credentials credentials, String folderName, long uid) {
        return withFolder(mailbox, credentials, folderName, Folder.READ_WRITE, folder -> {
            Message m = byUid(folder, uid);
            List<Attachment> attachments = new ArrayList<>();
            String text = text(m, attachments);
            m.setFlag(Flags.Flag.SEEN, true);
            Address[] from = m.getFrom();
            String[] ids = m.getHeader("Message-ID");
            return new Content(uid, name(from), address(from), addresses(m.getRecipients(Message.RecipientType.TO)),
                    addresses(m.getRecipients(Message.RecipientType.CC)), decode(m.getSubject()), date(m), text,
                    attachments, ids == null || ids.length == 0 ? null : ids[0], m.getFlags().contains(TAKEN_OVER));
        });
    }

    /** The file of an attachment. */
    byte[] attachment(Mailbox mailbox, Credentials credentials, String folderName, long uid, int index) {
        return withFolder(mailbox, credentials, folderName, Folder.READ_ONLY, folder -> {
            List<Part> parts = new ArrayList<>();
            collectAttachments(byUid(folder, uid), parts);
            if (index < 0 || index >= parts.size()) {
                throw new MailProblem(MailProblem.Kind.NOT_FOUND, null);
            }
            try (InputStream in = ResponseLimit.limit(parts.get(index).getInputStream(), MAX_MESSAGE_BYTES)) {
                return in.readAllBytes();
            }
        });
    }

    /** An attachment with its file, e.g. to forward it (requirement 218). */
    record File(String fileName, String contentType, byte[] content) {

        @Override
        public String toString() {
            return "File[size=" + content.length + ", redacted]";
        }
    }

    /** The files of the attachments with these indexes, in one connection; a missing one is {@code NOT_FOUND}. */
    List<File> files(Mailbox mailbox, Credentials credentials, String folderName, long uid, List<Integer> indexes) {
        return withFolder(mailbox, credentials, folderName, Folder.READ_ONLY, folder -> {
            List<Part> parts = new ArrayList<>();
            collectAttachments(byUid(folder, uid), parts);
            List<File> files = new ArrayList<>();
            for (int index : indexes) {
                if (index < 0 || index >= parts.size()) {
                    throw new MailProblem(MailProblem.Kind.NOT_FOUND, null);
                }
                Part part = parts.get(index);
                try (InputStream in = ResponseLimit.limit(part.getInputStream(), MAX_MESSAGE_BYTES)) {
                    String name = decode(part.getFileName());
                    files.add(new File(name.isBlank() ? "attachment-" + (index + 1) : name,
                            baseType(part.getContentType()), in.readAllBytes()));
                }
            }
            return files;
        });
    }

    /** The whole message as stored (.eml), e.g. to keep it in the correspondence. */
    byte[] raw(Mailbox mailbox, Credentials credentials, String folderName, long uid) {
        return withFolder(mailbox, credentials, folderName, Folder.READ_ONLY, folder -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byUid(folder, uid).writeTo(new LimitedOutput(out));
            return out.toByteArray();
        });
    }

    /**
     * Marks a message as taken into the correspondence with the keyword {@link #TAKEN_OVER}; servers that do not keep
     * own keywords are left as they are (the correspondence recognises the email by its Message-ID anyway).
     */
    void markTakenOver(Mailbox mailbox, Credentials credentials, String folderName, long uid) {
        withFolder(mailbox, credentials, folderName, Folder.READ_WRITE, folder -> {
            if (folder.getPermanentFlags().contains(Flags.Flag.USER)) {
                byUid(folder, uid).setFlags(new Flags(TAKEN_OVER), true);
            }
            return null;
        });
    }

    void seen(Mailbox mailbox, Credentials credentials, String folderName, long uid, boolean seen) {
        withFolder(mailbox, credentials, folderName, Folder.READ_WRITE, folder -> {
            byUid(folder, uid).setFlag(Flags.Flag.SEEN, seen);
            return null;
        });
    }

    /**
     * Moves a message into another folder of the mailbox (requirement 218): with MOVE in one step, else with UIDPLUS as
     * copy, {@code \Deleted} and UID EXPUNGE of this message only. Flags and keywords move with it.
     */
    void move(Mailbox mailbox, Credentials credentials, String folderName, long uid, String target) {
        withFolder(mailbox, credentials, folderName, Folder.READ_WRITE, folder -> {
            Message message = byUid(folder, uid);
            Folder destination = folder.getStore().getFolder(target);
            if (!destination.exists()) {
                throw new MailProblem(MailProblem.Kind.NOT_FOUND, null);
            }
            IMAPStore store = (IMAPStore) folder.getStore();
            move((IMAPFolder) folder, message, destination, capability -> hasCapability(store, capability));
            return null;
        });
    }

    private static boolean hasCapability(IMAPStore store, String capability) {
        try {
            return store.hasCapability(capability);
        } catch (MessagingException _) {
            return false;
        }
    }

    /**
     * Moves one message. Without MOVE and UIDPLUS it refuses: a plain EXPUNGE would also remove other messages another
     * program marked as deleted.
     */
    static void move(IMAPFolder folder, Message message, Folder destination, Predicate<String> capability)
            throws MessagingException {
        Message[] messages = {message};
        if (capability.test("MOVE")) {
            folder.moveUIDMessages(messages, destination);
        } else if (capability.test("UIDPLUS")) {
            folder.copyUIDMessages(messages, destination);
            folder.setFlags(messages, new Flags(Flags.Flag.DELETED), true);
            folder.expunge(messages);
        } else {
            throw new MailProblem(MailProblem.Kind.MOVE_UNSUPPORTED, null);
        }
    }

    /** Sends a message through the mailbox's SMTP server; returns it as sent (for "Sent" and the correspondence). */
    MimeMessage send(Mailbox mailbox, Credentials credentials, MessageBuilder builder) {
        try {
            Session session = smtpSession(mailbox, credentials);
            MimeMessage message = builder.build(session);
            message.saveChanges();
            try (Transport transport = session.getTransport()) {
                reachable(mailbox.smtpHost());
                transport.connect(mailbox.smtpHost(), mailbox.smtpPort(), credentials.username(),
                        credentials.secret());
                transport.sendMessage(message, message.getAllRecipients());
            }
            return message;
        } catch (MessagingException | IOException e) {
            throw problem(e);
        }
    }

    /** Puts a sent message into the folder for sent messages (by its usual English or German name), else into "Sent". */
    void appendSent(Mailbox mailbox, Credentials credentials, MimeMessage message) {
        withStore(mailbox, credentials, store -> {
            Folder sent = null;
            for (Folder folder : store.getDefaultFolder().list("*")) {
                String name = folder.getName();
                if (name.equalsIgnoreCase("Sent") || name.equalsIgnoreCase("Gesendet")
                        || name.equalsIgnoreCase("Sent Items") || name.equalsIgnoreCase("Gesendete Objekte")
                        || name.equalsIgnoreCase("Sent Messages")) {
                    sent = folder;
                    break;
                }
            }
            if (sent == null) {
                // Mailboxes without a folder for sent messages get one, as email programs do.
                sent = store.getFolder("Sent");
                if (!sent.exists()) {
                    sent.create(Folder.HOLDS_MESSAGES);
                }
            }
            message.setFlag(Flags.Flag.SEEN, true);
            sent.appendMessages(new Message[] {message});
            return null;
        });
    }

    @FunctionalInterface
    interface MessageBuilder {
        MimeMessage build(Session session) throws MessagingException, IOException;
    }

    @FunctionalInterface
    private interface StoreWork<T> {
        T run(Store store) throws MessagingException, IOException;
    }

    private <T> T withStore(Mailbox mailbox, Credentials credentials, StoreWork<T> work) {
        Session session = Session.getInstance(imapProperties(mailbox, credentials));
        try (Store store = session.getStore(mailbox.imapSecurity() == Security.SSL ? "imaps" : "imap")) {
            reachable(mailbox.imapHost());
            store.connect(mailbox.imapHost(), mailbox.imapPort(), credentials.username(), credentials.secret());
            return work.run(store);
        } catch (MessagingException | IOException e) {
            throw problem(e);
        }
    }

    private <T> T withFolder(Mailbox mailbox, Credentials credentials, String folderName, int mode,
            FolderWork<T> work) {
        return withStore(mailbox, credentials, store -> {
            Folder folder = store.getFolder(folderName == null || folderName.isBlank() ? "INBOX" : folderName);
            if (!folder.exists()) {
                throw new MailProblem(MailProblem.Kind.NOT_FOUND, null);
            }
            folder.open(mode);
            try {
                return work.run(folder);
            } finally {
                folder.close(false);
            }
        });
    }

    private static Message byUid(Folder folder, long uid) throws MessagingException {
        Message message = ((UIDFolder) folder).getMessageByUID(uid);
        if (message == null) {
            throw new MailProblem(MailProblem.Kind.NOT_FOUND, null);
        }
        return message;
    }

    private static Properties imapProperties(Mailbox mailbox, Credentials credentials) {
        String protocol = mailbox.imapSecurity() == Security.SSL ? "imaps" : "imap";
        Properties p = new Properties();
        p.put("mail.store.protocol", protocol);
        p.put("mail." + protocol + ".connectiontimeout", TIMEOUT);
        p.put("mail." + protocol + ".timeout", TIMEOUT);
        if (mailbox.imapSecurity() == Security.STARTTLS) {
            p.put("mail.imap.starttls.enable", "true");
            p.put("mail.imap.starttls.required", "true");
        }
        if (credentials.oauth()) {
            p.put("mail." + protocol + ".auth.mechanisms", "XOAUTH2");
        }
        return p;
    }

    private static Session smtpSession(Mailbox mailbox, Credentials credentials) {
        String protocol = mailbox.smtpSecurity() == Security.SSL ? "smtps" : "smtp";
        Properties p = new Properties();
        p.put("mail.transport.protocol", protocol);
        p.put("mail." + protocol + ".auth", "true");
        p.put("mail." + protocol + ".connectiontimeout", TIMEOUT);
        p.put("mail." + protocol + ".timeout", TIMEOUT);
        if (mailbox.smtpSecurity() == Security.STARTTLS) {
            p.put("mail.smtp.starttls.enable", "true");
            p.put("mail.smtp.starttls.required", "true");
        }
        if (credentials.oauth()) {
            p.put("mail." + protocol + ".auth.mechanisms", "XOAUTH2");
        }
        return Session.getInstance(p);
    }

    /** The text of a message: the plain part, else the HTML part reduced to text; attachments are listed. */
    private static String text(Part part, List<Attachment> attachments) throws MessagingException, IOException {
        List<Part> files = new ArrayList<>();
        collectAttachments(part, files);
        for (int i = 0; i < files.size(); i++) {
            Part file = files.get(i);
            attachments.add(new Attachment(i, decode(file.getFileName()), baseType(file.getContentType()),
                    file.getSize(), eInvoice(file)));
        }
        String plain = find(part, "text/plain");
        if (plain != null) {
            return plain;
        }
        String html = find(part, "text/html");
        return html == null ? "" : HtmlText.toText(html);
    }

    /** Whether a PDF or XML attachment is an e-invoice; larger files are not read (requirement 182). */
    private static boolean eInvoice(Part file) throws MessagingException, IOException {
        String name = file.getFileName() == null ? "" : decode(file.getFileName()).toLowerCase(Locale.ROOT);
        boolean candidate = name.endsWith(".xml") || name.endsWith(".pdf") || file.isMimeType("application/pdf")
                || file.isMimeType("application/xml") || file.isMimeType("text/xml");
        if (!candidate || file.getSize() > E_INVOICE_MAX_BYTES) {
            return false;
        }
        try (InputStream in = file.getInputStream()) {
            byte[] content = in.readNBytes(E_INVOICE_MAX_BYTES + 1);
            return content.length <= E_INVOICE_MAX_BYTES && EInvoiceFiles.detect(content);
        }
    }

    /** The beginning of a text part, at most {@link #MAX_TEXT_BYTES}; an unknown character set is read as Latin-1. */
    private static String textOf(Part part) throws MessagingException, IOException {
        Charset charset = StandardCharsets.ISO_8859_1;
        try {
            String name = new ContentType(part.getContentType()).getParameter("charset");
            charset = name == null ? charset : Charset.forName(MimeUtility.javaCharset(name));
        } catch (ParseException | IllegalArgumentException _) {
            // The text is still readable for the most part.
        }
        try (InputStream in = part.getInputStream()) {
            return new String(in.readNBytes(MAX_TEXT_BYTES), charset);
        }
    }

    /** Ends reading a message that is larger than any mail server accepts. */
    private static final class LimitedOutput extends FilterOutputStream {

        private long left = MAX_MESSAGE_BYTES;

        LimitedOutput(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int value) throws IOException {
            count(1);
            out.write(value);
        }

        @Override
        public void write(byte[] buffer, int offset, int length) throws IOException {
            count(length);
            out.write(buffer, offset, length);
        }

        private void count(int length) throws IOException {
            left -= length;
            if (left < 0) {
                throw new IOException("Message too large");
            }
        }
    }

    private static String find(Part part, String type) throws MessagingException, IOException {
        if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
            return null;
        }
        if (part.isMimeType(type)) {
            return textOf(part);
        }
        if (part.isMimeType("multipart/*") && part.getContent() instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                String found = find(multipart.getBodyPart(i), type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void collectAttachments(Part part, List<Part> files) throws MessagingException, IOException {
        if (part.isMimeType("multipart/*") && part.getContent() instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart body = multipart.getBodyPart(i);
                if (Part.ATTACHMENT.equalsIgnoreCase(body.getDisposition())
                        || (body.getFileName() != null && !body.isMimeType("multipart/*"))) {
                    files.add(body);
                } else {
                    collectAttachments(body, files);
                }
            }
        }
    }

    private static String baseType(String contentType) {
        return contentType == null ? "application/octet-stream" : contentType.split(";")[0].strip().toLowerCase();
    }

    private static Instant date(Message m) throws MessagingException {
        return m.getSentDate() != null ? m.getSentDate().toInstant()
                : m.getReceivedDate() != null ? m.getReceivedDate().toInstant() : null;
    }

    private static String name(Address[] from) {
        if (from == null || from.length == 0) {
            return "";
        }
        if (from[0] instanceof InternetAddress internet && internet.getPersonal() != null) {
            return internet.getPersonal();
        }
        return address(from);
    }

    private static String address(Address[] from) {
        if (from == null || from.length == 0) {
            return "";
        }
        return from[0] instanceof InternetAddress internet ? internet.getAddress() : from[0].toString();
    }

    private static List<String> addresses(Address[] addresses) {
        if (addresses == null) {
            return List.of();
        }
        return Arrays.stream(addresses).map(a -> a instanceof InternetAddress i ? i.toUnicodeString()
                : a.toString()).toList();
    }

    private static String decode(String value) {
        if (value == null) {
            return "";
        }
        try {
            return MimeUtility.decodeText(value);
        } catch (java.io.UnsupportedEncodingException _) {
            return value;
        }
    }

    private static MailProblem problem(Exception e) {
        if (e instanceof MailProblem p) {
            return p;
        }
        if (e instanceof AuthenticationFailedException) {
            return new MailProblem(MailProblem.Kind.AUTHENTICATION, e);
        }
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof java.net.ConnectException || cause instanceof java.net.UnknownHostException
                    || cause instanceof java.net.SocketTimeoutException || cause instanceof javax.net.ssl.SSLException) {
                return new MailProblem(MailProblem.Kind.CONNECTION, e);
            }
            cause = cause.getCause();
        }
        return new MailProblem(MailProblem.Kind.OTHER, e);
    }
}
