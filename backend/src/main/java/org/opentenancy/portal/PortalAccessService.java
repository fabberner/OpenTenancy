package org.opentenancy.portal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.communication.PortalAccessCodes;
import org.opentenancy.contacts.PortalContactQuery;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.organization.StaffLogins;
import org.opentenancy.portal.PortalAccessRepository.Access;
import org.opentenancy.portal.PortalAccessRepository.Found;
import org.opentenancy.portal.PortalAccessRepository.Kind;
import org.opentenancy.portal.PortalAccountRepository.Account;
import org.opentenancy.portal.PortalAccountRepository.Deactivation;
import org.opentenancy.portal.PortalAccountRepository.Status;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.logging.BusinessEvents;
import org.opentenancy.shared.security.RequestLimiter;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.EmailTemplates;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Access to the portal (requirement 027, decisions 89 and 90): invitations by email (link valid 30 days), access codes
 * for letters (valid 90 days), redeeming them with a Keycloak login, deactivation by staff and automatically six
 * months after the contact's last lease or ownership ended. Tokens and codes are stored only as hash.
 */
@Service
class PortalAccessService implements PortalAccessCodes {

    static final Duration INVITATION_VALIDITY = Duration.ofDays(30);
    static final Duration CODE_VALIDITY = Duration.ofDays(90);
    /** Accounts stay active this long after the last relation ended, so late statements still arrive. */
    static final int INACTIVE_AFTER_MONTHS = 6;
    /** Wrong tokens or codes per login and hour (requirement 027). */
    static final int MAX_WRONG_ATTEMPTS = 5;
    /** Lookups and redemptions per address and hour; several households may share one. */
    private static final int MAX_ATTEMPTS_PER_ADDRESS = 60;
    private static final Duration ATTEMPT_WINDOW = Duration.ofHours(1);

    private final PortalAccountRepository accounts;
    private final PortalAccessRepository accesses;
    private final PortalContactQuery contacts;
    private final PortalLeaseQuery leases;
    private final PortalOwnershipQuery ownerships;
    private final StaffLogins staff;
    private final OrganizationNames organizations;
    private final EmailDispatch emails;
    private final EmailTemplates emailTemplates;
    private final TransactionTemplate transactions;
    private final CorrespondenceLanguages languages;
    private final Clock clock;
    private final String publicUrl;
    /** Wrong attempts per login; in memory, as the application runs as one instance (ADR-009). */
    private final Map<String, Deque<Instant>> wrongAttempts = new ConcurrentHashMap<>();
    /** All attempts of an address, against trying codes with many logins. */
    private final RequestLimiter perAddress;

    PortalAccessService(PortalAccountRepository accounts, PortalAccessRepository accesses,
            PortalContactQuery contacts, PortalLeaseQuery leases, PortalOwnershipQuery ownerships, StaffLogins staff,
            OrganizationNames organizations, EmailDispatch emails, EmailTemplates emailTemplates,
            TransactionTemplate transactions, CorrespondenceLanguages languages, Clock clock,
            @Value("${app.public-url}") String publicUrl) {
        this.accounts = accounts;
        this.accesses = accesses;
        this.contacts = contacts;
        this.leases = leases;
        this.ownerships = ownerships;
        this.staff = staff;
        this.organizations = organizations;
        this.emails = emails;
        this.emailTemplates = emailTemplates;
        this.transactions = transactions;
        this.languages = languages;
        this.clock = clock;
        this.perAddress = new RequestLimiter(MAX_ATTEMPTS_PER_ADDRESS, ATTEMPT_WINDOW, clock);
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    // Staff side

    /** The contact's account and open invitation or code, as staff see it. */
    record PortalStatus(Account account, Access openAccess) {
    }

    @Transactional(readOnly = true)
    PortalStatus status(long contactId) {
        requireContact(contactId);
        return new PortalStatus(accounts.findByContact(contactId).orElse(null),
                accesses.findOpen(contactId, clock.instant()).orElse(null));
    }

    /** Invites the contact by email; earlier open invitations and codes stop working. */
    @Transactional
    PortalStatus invite(long contactId) {
        requireInvitable(contactId);
        String email = contacts.email(contactId).filter(e -> !e.isBlank())
                .orElseThrow(() -> new ConflictException(ProblemCodes.NO_EMAIL_ADDRESS,
                        "The contact has no email address. Create an access code for a letter instead."));
        String token = AccessCodes.newToken();
        accesses.withdrawOpen(contactId);
        long id = accesses.insert(contactId, Kind.EMAIL, AccessCodes.hash(token),
                clock.instant().plus(INVITATION_VALIDITY));
        String organization = organizations.name(TenantContext.currentTenant().orElseThrow());
        Language language = languages.forContact(contactId);
        // Owners who are not also tenants get the owner invitation (requirement 150).
        boolean owner = leases.tenantLeaseIds(contactId).isEmpty();
        RenderedEmail invitation = emailTemplates.portalInvitation(organization,
                publicUrl + "/portal/join?token=" + token, 30, owner, language.locale());
        DocumentLanguage.run(language,
                () -> emails.toAddress(EmailSource.PORTAL, id, email, invitation.subject(), invitation.text()));
        BusinessEvents.portalAccessGranted(contactId, "EMAIL");
        return status(contactId);
    }

    /** A code created for a letter; shown once, only its hash is stored. */
    record CreatedCode(String code, Instant expiresAt) {

        @Override
        public String toString() {
            return "CreatedCode[expiresAt=" + expiresAt + ", redacted]";
        }
    }

    /** Creates an access code for a letter; earlier open invitations and codes stop working. */
    @Transactional
    CreatedCode createCode(long contactId) {
        requireInvitable(contactId);
        BusinessEvents.portalAccessGranted(contactId, "CODE");
        return newCode(contactId);
    }

    @Override
    @Transactional
    public String forContact(long contactId) {
        return newCode(contactId).code();
    }

    @Override
    @Transactional
    public String forLease(long leaseId) {
        List<String> parts = new ArrayList<>();
        List<Long> tenants = leases.currentTenants(leaseId).stream().sorted()
                .filter(contactId -> accounts.findByContact(contactId)
                        .map(account -> account.status() != Status.ACTIVE).orElse(true))
                .toList();
        for (long contactId : tenants) {
            String code = newCode(contactId).code();
            parts.add(tenants.size() == 1 ? code : contacts.displayName(contactId).orElse("") + ": " + code);
        }
        return String.join("; ", parts);
    }

    /** Deactivates the account (decision 89); open invitations and codes stop working, too. */
    @Transactional
    PortalStatus deactivate(long contactId, int version) {
        Account account = accounts.findByContact(contactId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (account.status() != Status.ACTIVE) {
            throw new ConflictException(ProblemCodes.PORTAL_ACCOUNT_INACTIVE,
                    "The portal account is already deactivated.");
        }
        if (!accounts.deactivate(account.id(), version, Deactivation.STAFF, clock.instant())) {
            throw new ConcurrentModificationException();
        }
        accesses.withdrawOpen(contactId);
        return status(contactId);
    }

    /**
     * Deactivates the accounts of the bound organization whose contact has had no lease and no ownership for six months
     * (decision 89). Returns the number of deactivated accounts.
     */
    @Transactional
    int deactivateInactive() {
        LocalDate cutoff = LocalDate.now(clock).minusMonths(INACTIVE_AFTER_MONTHS);
        int count = 0;
        for (Account account : accounts.activeSince(clock.instant())) {
            if (!leases.tenantSince(account.contactId(), cutoff)
                    && !ownerships.ownerSince(account.contactId(), cutoff)
                    && accounts.deactivate(account.id(), null, Deactivation.AUTOMATIC, clock.instant())) {
                accesses.withdrawOpen(account.contactId());
                count++;
            }
        }
        return count;
    }

    // Portal side (logins without account)

    /** What the person sees before redeeming: only the organization, nothing about the contact. */
    record Preview(String organizationName) {
    }

    Preview lookup(String subject, String tokenOrCode, String address) {
        Found found = usable(subject, tokenOrCode, address);
        return TenantContext.callWithTenant(found.tenantId(),
                () -> new Preview(organizations.name(found.tenantId())));
    }

    /** The login, with the email from the token (personal data). */
    record Login(String subject, String email) {

        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    /**
     * Links the login to the contact of the invitation or code: creates the account, or reactivates the contact's
     * account with this login. Staff logins and logins of other contacts' accounts are rejected.
     */
    Preview redeem(Login login, String tokenOrCode, String address) {
        Found found = usable(login.subject(), tokenOrCode, address);
        if (staff.isStaff(login.subject())) {
            throw new ConflictException(ProblemCodes.PORTAL_LOGIN_IS_STAFF,
                    "This login belongs to the staff of a management company. Use another login for the portal.");
        }
        Optional<PortalAccountRepository.Login> existing = accounts.resolve(login.subject());
        return TenantContext.callWithTenant(found.tenantId(), () -> transactions.execute(status -> {
            Access access = accesses.find(found.accessId()).orElseThrow(PortalAccessService::invalid);
            if (existing.isPresent() && (existing.get().tenantId() != found.tenantId()
                    || existing.get().contactId() != access.contactId())) {
                throw new ConflictException(ProblemCodes.PORTAL_LOGIN_TAKEN,
                        "This login is already used for another portal access. Use another login.");
            }
            Instant now = clock.instant();
            long accountId = accounts.findByContact(access.contactId())
                    .map(account -> {
                        accounts.reactivate(account.id(), login.subject(), login.email(), now);
                        return account.id();
                    })
                    .orElseGet(() -> accounts.insert(access.contactId(), login.subject(), login.email(), now));
            if (!accesses.use(access.id(), accountId, now)) {
                throw invalid();
            }
            return new Preview(organizations.name(found.tenantId()));
        }));
    }

    /** Finds a usable access; counts wrong attempts per login and blocks after five within an hour. */
    private Found usable(String subject, String tokenOrCode, String address) {
        if (!perAddress.allow(RequestLimiter.network(address))) {
            throw new ConflictException(ProblemCodes.PORTAL_TOO_MANY_ATTEMPTS,
                    "Too many access codes from this address. Please try again in an hour.");
        }
        Instant attempt = startAttempt(subject);
        Optional<Found> found = accesses.findByHash(AccessCodes.hash(tokenOrCode));
        boolean usable = found.isPresent() && TenantContext.callWithTenant(found.get().tenantId(),
                () -> transactions.execute(status -> accesses.find(found.get().accessId())
                        .map(access -> access.usable(clock.instant())).orElse(false)));
        if (!usable) {
            throw invalid();
        }
        endAttempt(subject, attempt);
        return found.get();
    }

    /** Counts the attempt before looking the code up, so that parallel requests cannot try more codes. */
    private Instant startAttempt(String subject) {
        Deque<Instant> attempts = wrongAttempts.computeIfAbsent(subject, key -> new ArrayDeque<>());
        synchronized (attempts) {
            Instant now = clock.instant();
            attempts.removeIf(at -> at.isBefore(now.minus(ATTEMPT_WINDOW)));
            if (attempts.size() >= MAX_WRONG_ATTEMPTS) {
                throw new ConflictException(ProblemCodes.PORTAL_TOO_MANY_ATTEMPTS,
                        "Too many wrong access codes. Please try again in an hour.");
            }
            attempts.addLast(now);
            return now;
        }
    }

    /** A usable code does not count. */
    private void endAttempt(String subject, Instant attempt) {
        Deque<Instant> attempts = wrongAttempts.get(subject);
        synchronized (attempts) {
            attempts.removeLastOccurrence(attempt);
        }
    }

    private CreatedCode newCode(long contactId) {
        String code = AccessCodes.newCode();
        Instant expiresAt = clock.instant().plus(CODE_VALIDITY);
        accesses.withdrawOpen(contactId);
        accesses.insert(contactId, Kind.CODE, AccessCodes.hash(code), expiresAt);
        return new CreatedCode(code, expiresAt);
    }

    private void requireContact(long contactId) {
        if (contacts.displayName(contactId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** Only tenants and owners are invited; guarantors and others would see nothing (decision 91). */
    @Override
    public void requireInvitable(long contactId) {
        requireContact(contactId);
        if (leases.tenantLeaseIds(contactId).isEmpty() && !ownerships.hasOwnership(contactId)) {
            throw new ConflictException(ProblemCodes.PORTAL_NO_RELATION,
                    "Only tenants and owners can be invited to the portal.");
        }
    }

    private static ConflictException invalid() {
        return new ConflictException(ProblemCodes.PORTAL_ACCESS_INVALID,
                "The invitation or access code is no longer valid. Please ask your management for a new access code.");
    }
}
