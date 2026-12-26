package org.opentenancy.mail;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.mail.MailConnector.Content;
import org.opentenancy.mail.MailConnector.Credentials;
import org.opentenancy.mail.MailConnector.MailProblem;
import org.opentenancy.mail.MailConnector.Page;
import org.opentenancy.mail.MailboxRepository.AuthKind;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import org.opentenancy.mail.MailboxRepository.Settings;
import org.opentenancy.organization.CurrentUser;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.organization.StaffDirectory.StaffMember;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.SecretBox;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.security.OutboundAddresses;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.RequestLimiter;
import org.springframework.context.MessageSource;
import org.springframework.http.ProblemDetail;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Mailboxes of the organization and of its users (requirement 158, decisions 413, 415, 419): administrators manage the
 * shared ones, every user their own; the shared ones are read by users who may see personal data. Mail is read live
 * from the server; the password is encrypted and never leaves this service.
 */
@Service
class MailboxService {

    /**
     * Connection tests per user in ten minutes: every staff user may try servers of their own mailbox, and the answer
     * tells whether a server answered, so the tests are limited (finding 5.1 of the open-source audit).
     */
    static final int TESTS_PER_USER = 10;

    private final MailboxRepository mailboxes;
    private final MailConnector connector;
    private final SecretBox secrets;
    private final Clock clock;
    private final MailOAuth oauth;
    private final OutboundAddresses outbound;
    private final EmailDispatch emails;
    private final StaffDirectory staff;
    private final MessageSource messages;
    private final RequestLimiter tests;

    MailboxService(MailboxRepository mailboxes, MailConnector connector, SecretBox secrets, Clock clock,
            MailOAuth oauth, OutboundAddresses outbound, EmailDispatch emails, StaffDirectory staff,
            MessageSource messages) {
        this.mailboxes = mailboxes;
        this.connector = connector;
        this.secrets = secrets;
        this.clock = clock;
        this.oauth = oauth;
        this.outbound = outbound;
        this.emails = emails;
        this.staff = staff;
        this.messages = messages;
        this.tests = new RequestLimiter(TESTS_PER_USER, Duration.ofMinutes(10), clock);
    }

    /** The servers of a mailbox must not point into the installation (requirement 188, decision 548). */
    private void requireAllowedServers(Settings settings) {
        outbound.requireAllowed(settings.imapHost());
        outbound.requireAllowed(settings.smtpHost());
    }

    @Transactional(readOnly = true)
    List<Mailbox> visible(CurrentUser user) {
        return mailboxes.visible(user.userId(), readsShared(user));
    }

    /** Tries the settings before saving: signs in to IMAP and SMTP. */
    void test(CurrentUser user, Settings settings, String password) {
        if (!tests.allow("user:" + user.userId())) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many connection tests; please try again later.");
            problem.setProperty("code", ProblemCodes.TOO_MANY_REQUESTS);
            throw new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS, problem, null);
        }
        requireAllowedServers(settings);
        run(() -> {
            connector.check(new Mailbox(0, null, settings.address(), settings.displayName(), settings.authKind(),
                    settings.imapHost(), settings.imapPort(), settings.imapSecurity(), settings.smtpHost(),
                    settings.smtpPort(), settings.smtpSecurity(), settings.username(), null, null, null, false, 0),
                    new Credentials(settings.username(), password, false));
            return null;
        });
    }

    @Transactional
    Mailbox create(CurrentUser user, boolean shared, Settings settings, String password) {
        if (shared && !user.permissions().contains(Permission.ORGANIZATION_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        requireAllowedServers(settings);
        long id = mailboxes.insert(shared ? null : user.userId(), settings, encrypt(password));
        return mailboxes.find(id).orElseThrow();
    }

    @Transactional
    Mailbox update(CurrentUser user, long id, int version, Settings settings, String password) {
        Mailbox existing = managed(user, id);
        requireAllowedServers(settings);
        Settings kept = settings;
        String secret = password == null || password.isEmpty() ? null : encrypt(password);
        if (existing.authKind() == AuthKind.PASSWORD && secret == null && serversChanged(existing, settings)) {
            // The stored password goes only to the servers it was entered for (finding 5.4 of the open-source audit).
            throw new ConflictException(ProblemCodes.MAILBOX_PASSWORD_REQUIRED,
                    "The servers changed; enter the password again.");
        }
        if (existing.authKind() != AuthKind.PASSWORD) {
            // A signed-in mailbox keeps its sign-in and the servers of its provider, which get its access token.
            kept = new Settings(settings.address(), settings.displayName(), existing.authKind(),
                    existing.imapHost(), existing.imapPort(), existing.imapSecurity(), existing.smtpHost(),
                    existing.smtpPort(), existing.smtpSecurity(), existing.username());
            secret = null;
        }
        if (!mailboxes.update(id, version, kept, secret)) {
            throw new ConcurrentModificationException();
        }
        return mailboxes.find(id).orElseThrow();
    }

    private static boolean serversChanged(Mailbox existing, Settings settings) {
        return !existing.imapHost().equalsIgnoreCase(settings.imapHost()) || existing.imapPort() != settings.imapPort()
                || !existing.smtpHost().equalsIgnoreCase(settings.smtpHost())
                || existing.smtpPort() != settings.smtpPort();
    }

    @Transactional
    void delete(CurrentUser user, long id, int version) {
        managed(user, id);
        if (!mailboxes.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * Chooses the shared mailbox that sends the emails of the application (requirement 218); null: the installation's
     * server. Administrators only; personal mailboxes cannot be chosen.
     */
    @Transactional
    void systemSender(CurrentUser user, Long id) {
        if (!user.permissions().contains(Permission.ORGANIZATION_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (id != null && !mailboxes.find(id).map(Mailbox::shared).orElse(false)) {
            throw new FieldValidationException("mailboxId", "SharedMailboxRequired");
        }
        mailboxes.systemSender(id);
    }

    /** Signs in with the stored settings and records the result. */
    @Transactional
    Mailbox check(CurrentUser user, long id) {
        Mailbox mailbox = readable(user, id);
        String problem = null;
        try {
            connector.check(mailbox, credentials(mailbox));
        } catch (MailProblem e) {
            problem = e.kind().name();
        }
        mailboxes.checked(id, clock.instant(), problem);
        return mailboxes.find(id).orElseThrow();
    }

    List<String> folders(CurrentUser user, long id) {
        return read(user, id, mailbox -> connector.folders(mailbox, credentials(mailbox)));
    }

    Page messages(CurrentUser user, long id, String folder, int page, int size, String search) {
        return read(user, id, mailbox -> connector.messages(mailbox, credentials(mailbox), folder, page, size,
                search));
    }

    Content message(CurrentUser user, long id, String folder, long uid) {
        return read(user, id, mailbox -> connector.message(mailbox, credentials(mailbox), folder, uid));
    }

    byte[] attachment(CurrentUser user, long id, String folder, long uid, int index) {
        return read(user, id, mailbox -> connector.attachment(mailbox, credentials(mailbox), folder, uid, index));
    }

    void seen(CurrentUser user, long id, String folder, long uid, boolean seen) {
        read(user, id, mailbox -> {
            connector.seen(mailbox, credentials(mailbox), folder, uid, seen);
            return null;
        });
    }

    /**
     * Moves a message into another folder of the same mailbox (requirement 218); the target must be one of the
     * mailbox's folders and not the source.
     */
    void move(CurrentUser user, long id, String folder, long uid, String target) {
        read(user, id, mailbox -> {
            Credentials credentials = credentials(mailbox);
            String source = folder == null || folder.isBlank() ? "INBOX" : folder;
            if (target == null || target.equals(source)
                    || !connector.folders(mailbox, credentials).contains(target)) {
                throw new FieldValidationException("target", "UnknownFolder");
            }
            connector.move(mailbox, credentials, source, uid, target);
            return null;
        });
    }

    /** The whole message, for the correspondence (requirement 159). */
    byte[] raw(CurrentUser user, long id, String folder, long uid) {
        return read(user, id, mailbox -> connector.raw(mailbox, credentials(mailbox), folder, uid));
    }

    /** Marks the message as taken into the correspondence (requirement 159). */
    void markTakenOver(CurrentUser user, long id, String folder, long uid) {
        read(user, id, mailbox -> {
            connector.markTakenOver(mailbox, credentials(mailbox), folder, uid);
            return null;
        });
    }

    /** The providers the operator registered for signing in (requirement 161). */
    List<MailOAuth.Provider> oauthProviders() {
        return oauth.configured();
    }

    /**
     * Starts signing in a Microsoft 365 or Google mailbox (requirement 161): a new one, or again for an existing one
     * whose sign-in expired. Returns the address of the provider's login page.
     */
    String startOAuth(CurrentUser user, MailOAuth.Provider provider, boolean shared, String displayName,
            Long mailboxId) {
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.MAILBOX_NO_KEY,
                    "The installation has no APP_SECRET_KEY; mailboxes cannot be used.");
        }
        boolean forShared = shared;
        if (mailboxId != null) {
            Mailbox existing = managed(user, mailboxId);
            requireProvider(existing, provider);
            forShared = existing.shared();
        } else if (shared && !user.permissions().contains(Permission.ORGANIZATION_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        boolean chosenShared = forShared;
        return run(() -> oauth.start(provider, user.tenantId(), user.userId(), chosenShared, displayName,
                mailboxId));
    }

    /** A mailbox is signed in again only with the provider it was connected with. */
    private static void requireProvider(Mailbox mailbox, MailOAuth.Provider provider) {
        if (mailbox.authKind() != provider.authKind) {
            throw new ConflictException(ProblemCodes.MAIL_AUTHENTICATION,
                    "The mailbox is not connected with this provider.");
        }
    }

    /**
     * Completes the sign-in with the provider's code (called within the tenant and user that started it): stores the
     * refresh token encrypted and returns the mailbox. A mailbox of the same owner and address is signed in again.
     */
    @Transactional
    long completeOAuth(MailOAuth.Pending started, String code) {
        MailOAuth.Tokens tokens = run(() -> oauth.exchange(started, code));
        String secret = secrets.encrypt(tokens.refreshToken());
        MailOAuth.Provider provider = started.provider();
        Long existing = started.mailboxId() != null ? started.mailboxId()
                : tokens.address() == null ? null
                : mailboxes.findOwned(started.shared() ? null : started.userId(), tokens.address())
                        .filter(m -> m.authKind() == provider.authKind).map(Mailbox::id).orElse(null);
        if (existing != null) {
            Mailbox mailbox = mailboxes.find(existing).orElseThrow();
            requireProvider(mailbox, provider);
            if (!mailbox.username().equalsIgnoreCase(tokens.address())) {
                throw new ConflictException(ProblemCodes.MAIL_AUTHENTICATION,
                        "The sign-in belongs to another mailbox.");
            }
            mailboxes.secret(existing, secret);
            mailboxes.checked(existing, clock.instant(), null);
            oauth.forget(existing);
            announce(existing, tokens.address(), started, provider);
            return existing;
        }
        if (tokens.address() == null) {
            throw new ConflictException(ProblemCodes.MAIL_AUTHENTICATION, "The provider named no email address.");
        }
        Settings settings = new Settings(tokens.address(), started.displayName(), provider.authKind,
                provider.imapHost, provider.imapPort, provider.imapSecurity, provider.smtpHost, provider.smtpPort,
                provider.smtpSecurity, tokens.address());
        long id = mailboxes.insert(started.shared() ? null : started.userId(), settings, secret);
        mailboxes.checked(id, clock.instant(), null);
        announce(id, tokens.address(), started, provider);
        return id;
    }

    /**
     * Tells the mailbox itself that it was signed in (requirement 188, decision 549): whoever owns it learns which
     * user of which organization connected it and can revoke the access with the provider. The sign-in itself is in
     * the audit log through the mailbox row.
     */
    private void announce(long mailboxId, String address, MailOAuth.Pending started, MailOAuth.Provider provider) {
        Optional<StaffMember> user = staff.active(started.userId());
        Language language = user.flatMap(u -> Language.of(u.language())).orElse(Language.DE);
        Locale locale = language.locale();
        String providerName = messages.getMessage("mailbox.connected.provider." + provider.name(), null, locale);
        String subject = messages.getMessage("mailbox.connected.subject", null, locale);
        String text = messages.getMessage("mailbox.connected.text", new Object[] {address,
                user.map(StaffMember::email).orElse("-"), providerName}, locale);
        DocumentLanguage.run(language, () -> emails.toAddress(EmailSource.MAILBOX, mailboxId, address,
                subject, text));
    }

    /** A mailbox the user may read and use (requirements 159, 160). */
    @Transactional(readOnly = true)
    Mailbox readable(CurrentUser user, long id) {
        Mailbox mailbox = mailboxes.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        boolean allowed = mailbox.shared() ? readsShared(user) : mailbox.userId() == user.userId();
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return mailbox;
    }

    /** How to sign in to the mailbox: the decrypted password, or a fresh OAuth access token (requirement 161). */
    Credentials credentials(Mailbox mailbox) {
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.MAILBOX_NO_KEY,
                    "The installation has no APP_SECRET_KEY; mailboxes cannot be used.");
        }
        if (mailbox.secret() == null) {
            throw new ConflictException(ProblemCodes.MAIL_AUTHENTICATION, "The mailbox has no sign-in.");
        }
        String secret = secrets.decrypt(mailbox.secret());
        if (mailbox.authKind() == AuthKind.PASSWORD) {
            return new Credentials(mailbox.username(), secret, false);
        }
        MailOAuth.Access access = oauth.accessToken(mailbox, secret);
        if (access.newRefreshToken() != null) {
            // Microsoft rotates refresh tokens; the new one replaces the stored one.
            mailboxes.secret(mailbox.id(), secrets.encrypt(access.newRefreshToken()));
        }
        return new Credentials(mailbox.username(), access.token(), true);
    }

    private <T> T read(CurrentUser user, long id, Function<Mailbox, T> work) {
        Mailbox mailbox = readable(user, id);
        return run(() -> work.apply(mailbox));
    }

    /** Translates the problems of the server into problem codes. */
    static <T> T run(java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (MailProblem e) {
            String code = switch (e.kind()) {
                case AUTHENTICATION -> ProblemCodes.MAIL_AUTHENTICATION;
                case CONNECTION -> ProblemCodes.MAIL_CONNECTION;
                case NOT_FOUND -> ProblemCodes.MAIL_NOT_FOUND;
                case MOVE_UNSUPPORTED -> ProblemCodes.MAIL_MOVE_UNSUPPORTED;
                case OTHER -> ProblemCodes.MAIL_ERROR;
            };
            throw new ConflictException(code, "The mailbox server: " + e.kind().name().toLowerCase());
        }
    }

    private Mailbox managed(CurrentUser user, long id) {
        Mailbox mailbox = readable(user, id);
        if (mailbox.shared() && !user.permissions().contains(Permission.ORGANIZATION_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return mailbox;
    }

    private String encrypt(String password) {
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.MAILBOX_NO_KEY,
                    "The installation has no APP_SECRET_KEY; mailboxes cannot be used.");
        }
        return password == null || password.isEmpty() ? null : secrets.encrypt(password);
    }

    private static boolean readsShared(CurrentUser user) {
        return user.permissions().contains(Permission.PERSONAL_DATA_READ);
    }
}
