package org.opentenancy.organization;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.organization.InvitationRepository.Found;
import org.opentenancy.organization.InvitationRepository.Invitation;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.logging.BusinessEvents;
import org.opentenancy.shared.security.PortalLogins;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.EmailTemplates;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Invitations of colleagues (requirement 022, decision 72): the administrator invites by email, the colleague opens
 * the link, logs in or registers with Keycloak and accepts. The random token is only in the email; the database keeps
 * its SHA-256 hash, so a database copy cannot be used to join an organization.
 */
@Service
class InvitationService {

    static final Duration VALIDITY = Duration.ofDays(7);
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final InvitationRepository invitations;
    private final AppUserRepository users;
    private final OrganizationRepository organizations;
    private final EmailDispatch emails;
    private final EmailTemplates emailTemplates;
    private final PortalLogins portal;
    private final TransactionTemplate transactions;
    private final CorrespondenceLanguages languages;
    private final Clock clock;
    private final String publicUrl;

    InvitationService(InvitationRepository invitations, AppUserRepository users, OrganizationRepository organizations,
            EmailDispatch emails, EmailTemplates emailTemplates, PortalLogins portal,
            TransactionTemplate transactions, CorrespondenceLanguages languages, Clock clock,
            @Value("${app.public-url}") String publicUrl) {
        this.invitations = invitations;
        this.users = users;
        this.organizations = organizations;
        this.emails = emails;
        this.emailTemplates = emailTemplates;
        this.portal = portal;
        this.transactions = transactions;
        this.languages = languages;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Transactional(readOnly = true)
    List<Invitation> open() {
        return invitations.findOpen();
    }

    /** Invites a colleague and queues the invitation email. */
    @Transactional
    Invitation invite(String email, Set<Role> roles) {
        String address = email.strip();
        Instant now = clock.instant();
        if (users.existsWithEmail(address) || invitations.existsOpenFor(address, now)) {
            throw new ConflictException(ProblemCodes.USER_EXISTS,
                    "A user or an open invitation with this email address exists already.");
        }
        String token = newToken();
        long id = invitations.insert(address, roles, hash(token), now.plus(VALIDITY));
        send(id, address, token);
        BusinessEvents.userInvited(id);
        return invitations.find(id).orElseThrow();
    }

    /**
     * Invites the first administrator of a new installation (requirement 081) and returns the link, which the
     * bootstrap hands to {@code setup.sh}; it is never logged. Requires the new organization to be bound.
     */
    @Transactional
    String inviteFirstAdministrator(String email) {
        String address = email.strip();
        String token = newToken();
        long id = invitations.insert(address, Set.of(Role.ADMIN), hash(token), clock.instant().plus(VALIDITY));
        send(id, address, token);
        return link(token);
    }

    /** Sends an open invitation again with a new link; the old link stops working. */
    @Transactional
    Invitation resend(long id) {
        Invitation invitation = find(id);
        String token = newToken();
        if (!invitations.renew(id, hash(token), clock.instant().plus(VALIDITY))) {
            throw invalid();
        }
        send(id, invitation.email(), token);
        return invitations.find(id).orElseThrow();
    }

    @Transactional
    void withdraw(long id) {
        find(id);
        if (!invitations.withdraw(id)) {
            throw invalid();
        }
    }

    /** What the invited person sees before accepting. */
    record Preview(String organizationName, Set<Role> roles) {
    }

    /** Runs without organization: the logged-in person is not a member yet. */
    Preview lookup(String token) {
        Found found = usable(token);
        return TenantContext.callWithTenant(found.tenantId(), () -> transactions.execute(status -> {
            Invitation invitation = invitations.find(found.invitationId()).orElseThrow(InvitationService::invalid);
            return new Preview(organizations.find(found.tenantId()).orElseThrow().name(), invitation.roles());
        }));
    }

    /** The accepting login: Keycloak subject plus name and email from the token (personal data). */
    record Login(String subject, String displayName, String email, boolean emailVerified) {

        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    /**
     * Creates the user in the invitation's organization with the invited roles. The login must have the invited email
     * address, verified by Keycloak: whoever got hold of the link alone cannot join.
     */
    Preview accept(String token, Login login) {
        Found found = usable(token);
        if (users.resolve(login.subject()).isPresent()) {
            throw new ConflictException(ProblemCodes.ALREADY_MEMBER,
                    "This login already belongs to an organization. Log in with another account to accept.");
        }
        if (portal.isPortalLogin(login.subject())) {
            throw new ConflictException(ProblemCodes.PORTAL_LOGIN_IS_STAFF,
                    "This login is used for the tenant and owner portal. Log in with another account to accept.");
        }
        return TenantContext.callWithTenant(found.tenantId(), () -> transactions.execute(status -> {
            Invitation invitation = invitations.find(found.invitationId()).orElseThrow(InvitationService::invalid);
            if (!login.emailVerified() || login.email() == null || !login.email().equalsIgnoreCase(invitation.email())) {
                throw new ConflictException(ProblemCodes.INVITATION_OTHER_EMAIL,
                        "The invitation belongs to another email address. Log in with the invited address.");
            }
            long userId = users.insert(login.subject(), login.displayName(), login.email());
            users.replaceRoles(userId, invitation.roles());
            if (!invitations.accept(invitation.id(), userId, clock.instant())) {
                throw invalid();
            }
            return new Preview(organizations.find(found.tenantId()).orElseThrow().name(), invitation.roles());
        }));
    }

    private Found usable(String token) {
        Optional<Found> found = invitations.findByTokenHash(hash(token));
        if (found.isEmpty()) {
            throw invalid();
        }
        boolean usable = TenantContext.callWithTenant(found.get().tenantId(), () -> transactions.execute(
                status -> invitations.find(found.get().invitationId())
                        .map(invitation -> invitation.usable(clock.instant())).orElse(false)));
        if (!usable) {
            throw invalid();
        }
        return found.get();
    }

    private Invitation find(long id) {
        return invitations.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void send(long id, String email, String token) {
        String organization = organizations.find(TenantContext.currentTenant().orElseThrow()).orElseThrow().name();
        String link = link(token);
        Language language = languages.organization();
        RenderedEmail invitation = emailTemplates.staffInvitation(organization, link, 7, language.locale());
        DocumentLanguage.run(language,
                () -> emails.toAddress(EmailSource.INVITATION, id, email, invitation.subject(), invitation.text()));
    }

    private String link(String token) {
        return publicUrl + "/invitation?token=" + token;
    }

    private static ConflictException invalid() {
        return new ConflictException(ProblemCodes.INVITATION_INVALID,
                "The invitation is no longer valid. Ask for a new invitation.");
    }

    private static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
