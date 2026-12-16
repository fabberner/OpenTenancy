package org.opentenancy.portal;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

import org.opentenancy.accounting.MissingRent;
import org.opentenancy.accounting.MissingRent.MissingCharge;
import org.opentenancy.accounting.PortalRentAccountQuery;
import org.opentenancy.accounting.PortalRentAccountQuery.Account;
import org.opentenancy.contacts.PortalContactQuery.Channels;
import org.opentenancy.contacts.PortalContactQuery.Profile;
import org.opentenancy.contacts.PortalContactQuery;
import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.documents.PortalDocuments.SharedDocument;
import org.opentenancy.documents.PortalDocuments;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.portal.PortalScope.Scope;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.tour.TourState;
import org.opentenancy.tenancy.PortalLeaseQuery.PortalBuilding;
import org.opentenancy.tenancy.PortalLeaseQuery.PortalLease;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.opentenancy.tickets.PortalTickets.DamageReport;
import org.opentenancy.tickets.PortalTickets.PortalTicket;
import org.opentenancy.tickets.PortalTickets.PortalTicketEvent;
import org.opentenancy.tickets.PortalTickets;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant portal (requirement 027): every operation starts from the {@link Scope} of the request, so a portal user
 * reaches only their own leases, documents, tickets and contact.
 */
@Service
class PortalService {

    private final PortalScope scopes;
    private final PortalAccountRepository accounts;
    private final PortalLeaseQuery leases;
    private final PortalOwnershipQuery ownerships;
    private final PortalRentAccountQuery rentAccounts;
    private final MissingRent missingRent;
    private final PortalDocuments documents;
    private final PortalTickets tickets;
    private final PortalContactQuery contacts;
    private final OrganizationNames organizations;
    private final Clock clock;

    PortalService(PortalScope scopes, PortalAccountRepository accounts, PortalLeaseQuery leases,
            PortalOwnershipQuery ownerships, PortalRentAccountQuery rentAccounts, MissingRent missingRent,
            PortalDocuments documents, PortalTickets tickets, PortalContactQuery contacts,
            OrganizationNames organizations, Clock clock) {
        this.scopes = scopes;
        this.accounts = accounts;
        this.leases = leases;
        this.ownerships = ownerships;
        this.rentAccounts = rentAccounts;
        this.missingRent = missingRent;
        this.documents = documents;
        this.tickets = tickets;
        this.contacts = contacts;
        this.organizations = organizations;
        this.clock = clock;
    }

    /** The portal user: name, organization, what they are, notification settings. */
    record Me(String displayName, String organizationName, boolean tenant, boolean owner, boolean notifyDocuments,
            boolean notifyTickets, TourState tour, String language, String organizationLanguage,
            int sessionTimeoutMinutes, String colourScheme) {

        @Override
        public String toString() {
            return "Me[tenant=" + tenant + ", owner=" + owner + ", redacted]";
        }
    }

    /** Records the login (with the email of the token) and returns who is logged in. */
    @Transactional
    Me me(PortalAuthentication authentication, String loginEmail) {
        Scope scope = scopes.of(authentication);
        accounts.recordLogin(scope.portalAccountId(), loginEmail, clock.instant());
        PortalAccountRepository.Account account = accounts.find(scope.portalAccountId()).orElseThrow();
        return new Me(contacts.displayName(scope.contactId()).orElse(""), organizations.name(authentication.tenantId()),
                !scope.leaseIds().isEmpty(), ownerships.hasOwnership(scope.contactId()), account.notifyDocuments(),
                account.notifyTickets(), accounts.tour(account.id()),
                contacts.correspondenceLanguage(scope.contactId()).orElse(null),
                organizations.language(authentication.tenantId()),
                organizations.sessionTimeoutMinutes(authentication.tenantId()),
                organizations.colourScheme(authentication.tenantId()));
    }

    /** The portal language is the correspondence language of the contact (requirement 087, decision 261). */
    @Transactional
    void setLanguage(PortalAuthentication authentication, String language) {
        contacts.setCorrespondenceLanguage(scopes.of(authentication).contactId(), language);
    }

    /** The portal user's own tour state (requirement 052). */
    void setTour(PortalAuthentication authentication, TourState state) {
        accounts.setTour(scopes.of(authentication).portalAccountId(), state, clock.instant());
    }

    /** A lease with the buildings of its property (places of damage reports). */
    record LeaseView(PortalLease lease, List<PortalBuilding> buildings) {
    }

    @Transactional(readOnly = true)
    List<LeaseView> leases(PortalAuthentication authentication) {
        Scope scope = scopes.of(authentication);
        return leases.leases(scope.leaseIds()).stream()
                .map(lease -> new LeaseView(lease, leases.buildings(lease.id()))).toList();
    }

    @Transactional(readOnly = true)
    Account account(PortalAuthentication authentication, long leaseId) {
        scopes.of(authentication).requireLease(leaseId);
        return rentAccounts.account(leaseId);
    }

    /** Charges of a lease of the portal user that are missing (requirement 066). */
    @Transactional(readOnly = true)
    List<MissingCharge> missingRent(PortalAuthentication authentication, long leaseId) {
        scopes.of(authentication).requireLease(leaseId);
        return missingRent.ofLease(leaseId);
    }

    @Transactional(readOnly = true)
    PageResponse<SharedDocument> documents(PortalAuthentication authentication, PageQuery query) {
        Scope scope = scopes.of(authentication);
        return documents.list(scopes.documents(scope), query);
    }

    /** The file of a shared document of the scope; others are not found. */
    @Transactional(readOnly = true)
    SharedContent content(PortalAuthentication authentication, long documentId) {
        Scope scope = scopes.of(authentication);
        return documents.content(documentId, scopes.documents(scope));
    }

    @Transactional(readOnly = true)
    List<PortalTicket> tickets(PortalAuthentication authentication) {
        return tickets.reportedBy(authentication.contactId());
    }

    /** A reported ticket with its visible history and photos. */
    record TicketDetails(PortalTicket ticket, List<PortalTicketEvent> events, List<SharedDocument> photos) {
    }

    @Transactional(readOnly = true)
    TicketDetails ticket(PortalAuthentication authentication, long ticketId) {
        Scope scope = scopes.of(authentication);
        PortalTicket ticket = tickets.find(ticketId, scope.contactId()).orElseThrow(PortalScope::notFound);
        return new TicketDetails(ticket, tickets.events(ticketId), documents.ofTicket(ticket.id()));
    }

    /** What the tenant enters; the place is a unit of the lease or a building of its property. */
    record Report(long leaseId, Long unitId, Long buildingId, String title, String description, boolean urgent,
            boolean contactConsent) {

        @Override
        public String toString() {
            return "Report[leaseId=" + leaseId + ", redacted]";
        }
    }

    @Transactional
    TicketDetails report(PortalAuthentication authentication, Report report) {
        Scope scope = scopes.of(authentication);
        scope.requireLease(report.leaseId());
        if ((report.unitId() == null) == (report.buildingId() == null)) {
            throw new FieldValidationException("unitId", "OnePlace");
        }
        if (report.unitId() != null && !leases.unitIds(report.leaseId()).contains(report.unitId())) {
            throw new FieldValidationException("unitId", "UnitOfLease");
        }
        if (report.buildingId() != null && leases.buildings(report.leaseId()).stream()
                .noneMatch(b -> b.buildingId() == report.buildingId())) {
            throw new FieldValidationException("buildingId", "BuildingOfLease");
        }
        PortalLease lease = leases.leases(List.of(report.leaseId())).getFirst();
        PortalTicket ticket = tickets.report(scope.contactId(), new DamageReport(lease.propertyId(),
                report.buildingId(), report.unitId(), report.title(), report.description(), report.urgent(),
                report.contactConsent()));
        return ticket(authentication, ticket.id());
    }

    @Transactional
    SharedDocument addPhoto(PortalAuthentication authentication, long ticketId, String fileName, byte[] content) {
        Scope scope = scopes.of(authentication);
        tickets.find(ticketId, scope.contactId()).orElseThrow(PortalScope::notFound);
        tickets.requireOpen(ticketId);
        return documents.storeTicketPhoto(ticketId, fileName, content);
    }

    @Transactional
    TicketDetails comment(PortalAuthentication authentication, long ticketId, String text) {
        Scope scope = scopes.of(authentication);
        tickets.find(ticketId, scope.contactId()).orElseThrow(PortalScope::notFound);
        tickets.comment(ticketId, text, scope.portalAccountId());
        return ticket(authentication, ticketId);
    }

    /** The reporter says the repair reported done is not done (requirement 184, decision 530). */
    @Transactional
    TicketDetails notDone(PortalAuthentication authentication, long ticketId, String note) {
        Scope scope = scopes.of(authentication);
        tickets.find(ticketId, scope.contactId()).orElseThrow(PortalScope::notFound);
        tickets.notDone(ticketId, note, scope.portalAccountId());
        return ticket(authentication, ticketId);
    }

    /** Name and channels of the contact with the notification settings of the account. */
    record ProfileView(Profile profile, PortalAccountRepository.Switches switches, int accountVersion) {
    }

    @Transactional(readOnly = true)
    ProfileView profile(PortalAuthentication authentication) {
        PortalAccountRepository.Account account = accounts.find(authentication.portalAccountId()).orElseThrow();
        Profile profile = contacts.profile(authentication.contactId()).orElseThrow(PortalScope::notFound);
        return new ProfileView(profile, new PortalAccountRepository.Switches(account.notifyDocuments(),
                account.notifyTickets(), account.notifyReplies(), account.notifyLetters(), account.notifyReadings()),
                account.version());
    }

    /**
     * Changes phone numbers, email address, correspondence language (requirement 057) and notification settings
     * (decision 94); recorded in the audit log.
     */
    @Transactional
    ProfileView updateProfile(PortalAuthentication authentication, Channels channels, int contactVersion,
            PortalAccountRepository.Switches switches, int accountVersion) {
        Profile current = contacts.profile(authentication.contactId()).orElseThrow(PortalScope::notFound);
        if (!Objects.equals(current.email(), channels.email())
                || !Objects.equals(current.phoneLandline(), channels.phoneLandline())
                || !Objects.equals(current.phoneMobile(), channels.phoneMobile())
                || !Objects.equals(current.correspondenceLanguage(), channels.correspondenceLanguage())) {
            contacts.updateChannels(authentication.contactId(), contactVersion, channels);
        } else if (current.version() != contactVersion) {
            throw new ConcurrentModificationException();
        }
        if (!accounts.setNotifications(authentication.portalAccountId(), accountVersion, switches)) {
            throw new ConcurrentModificationException();
        }
        return profile(authentication);
    }
}
