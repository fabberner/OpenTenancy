package org.opentenancy.portal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.contacts.PortalContactQuery;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.DocumentShared;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.portal.PortalAccountRepository.Account;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.property.ReadingRequestNotice;
import org.opentenancy.property.SubsidyEndConfirmed;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.EmailTemplates;
import org.opentenancy.templates.EmailTemplates.Notification;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.opentenancy.tickets.TicketReplied;
import org.opentenancy.tickets.TicketStatusChanged;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Notifications of portal users (decisions 95 and 385): a shared document, a new letter, news on a damage report or
 * request, a reply of the management and a request for meter readings. Each one appears in the bell of the portal
 * (requirement 145); an email follows if the switch of its kind is on in the profile. The email names no content, only
 * that something new is in the portal, with a link. Several notifications of one action (e.g. a letter and a statement
 * of one run) go to a person in one email "n new messages". Queued in the same transaction (outbox, ADR-014); the
 * actor is not notified.
 */
@Component
class PortalNotifications {

    private final PortalOwnershipQuery ownerships;
    private final CorrespondenceLanguages languages;
    private final Clock clock;
    private final PortalAccountRepository accounts;
    private final PortalLeaseQuery leases;
    private final PortalContactQuery contacts;
    private final OrganizationNames organizations;
    private final EmailDispatch emails;
    private final EmailTemplates emailTemplates;
    private final NotificationService bell;
    private final String publicUrl;

    PortalNotifications(PortalAccountRepository accounts, PortalLeaseQuery leases, PortalContactQuery contacts,
            OrganizationNames organizations, EmailDispatch emails, EmailTemplates emailTemplates,
            PortalOwnershipQuery ownerships, CorrespondenceLanguages languages, Clock clock, NotificationService bell,
            @Value("${app.public-url}") String publicUrl) {
        this.ownerships = ownerships;
        this.languages = languages;
        this.clock = clock;
        this.accounts = accounts;
        this.leases = leases;
        this.contacts = contacts;
        this.organizations = organizations;
        this.emails = emails;
        this.emailTemplates = emailTemplates;
        this.bell = bell;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** What happened for the portal user: the bell entry, the switch of the email and the email itself. */
    private record Occasion(NotificationKind bellKind, String recordTable, Predicate<Account> wanted,
            Notification email, String path) {
    }

    @EventListener
    void onDocumentShared(DocumentShared event) {
        Set<Long> recipients = new HashSet<>();
        if (event.leaseId() != null) {
            recipients.addAll(leases.currentTenants(event.leaseId()));
        } else if (event.contactId() != null) {
            recipients.add(event.contactId());
        } else if (event.propertyId() != null) {
            recipients.addAll(leases.currentTenantsOfProperty(event.propertyId(), event.unitId()));
        }
        // Photos of damage reports are added by the reporter or seen with the report; no email.
        boolean letter = event.category() == DocumentCategory.LETTER;
        notify(recipients, event.documentId(), letter
                ? new Occasion(NotificationKind.PORTAL_LETTER, "document", Account::notifyLetters,
                        Notification.LETTER, "/portal/documents")
                : new Occasion(NotificationKind.PORTAL_DOCUMENT, "document", Account::notifyDocuments,
                        Notification.DOCUMENT, "/portal/documents"));
    }

    @EventListener
    void onTicketStatusChanged(TicketStatusChanged event) {
        if (event.reporterContactId() == null) {
            return;
        }
        notify(Set.of(event.reporterContactId()), event.ticketId(), new Occasion(NotificationKind.PORTAL_STATUS,
                "ticket", Account::notifyTickets, Notification.TICKET, "/portal/tickets/" + event.ticketId()));
    }

    /** The management commented a damage report so that the reporter sees it (requirement 145). */
    @EventListener
    void onTicketReplied(TicketReplied event) {
        notify(Set.of(event.reporterContactId()), event.ticketId(), new Occasion(NotificationKind.PORTAL_REPLY,
                "ticket", Account::notifyReplies, Notification.REPLY, "/portal/tickets/" + event.ticketId()));
    }

    /**
     * The management confirmed the end of a subsidy binding: the owners with portal access are informed (decision
     * 144).
     */
    @EventListener
    void onSubsidyEndConfirmed(SubsidyEndConfirmed event) {
        if (event.byOwner()) {
            return;
        }
        Set<Long> owners = new HashSet<>(ownerships.currentOwners(event.unitId(), LocalDate.now(clock)));
        notify(owners, event.unitId(), new Occasion(NotificationKind.PORTAL_STATUS, "unit", Account::notifyDocuments,
                Notification.SUBSIDY, "/portal/ownership"));
    }

    /** The management asks the tenants for their meter readings, or reminds them once (requirement 060). */
    @EventListener
    void onReadingRequest(ReadingRequestNotice notice) {
        notify(new HashSet<>(notice.contactIds()), notice.readingRequestId(), new Occasion(
                NotificationKind.PORTAL_READING, "reading_request", Account::notifyReadings,
                notice.reminder() ? Notification.READING_REMINDER : Notification.READING, "/portal/meter-readings"));
    }

    /** The management offers appointments to choose from (requirement 177). */
    @EventListener
    void onAppointmentsOffered(org.opentenancy.appointments.AppointmentOffers.Offered event) {
        notify(new HashSet<>(event.contactIds()), event.offerId(), new Occasion(NotificationKind.PORTAL_APPOINTMENT,
                "appointment_offer", Account::notifyReplies, Notification.APPOINTMENT, "/portal/appointments"));
    }

    /** A circular of the management is in the portal (requirement 178). */
    @EventListener
    void onCircularPublished(org.opentenancy.communication.CircularPublished event) {
        notify(new HashSet<>(event.contactIds()), event.circularId(), new Occasion(NotificationKind.PORTAL_CIRCULAR,
                "circular", Account::notifyDocuments, Notification.CIRCULAR, "/portal/notices"));
    }

    /** A request was decided (requirement 059): the requester is informed. */
    void requestChanged(long contactId, long requestId) {
        notify(Set.of(contactId), requestId, new Occasion(NotificationKind.PORTAL_STATUS, "portal_request",
                Account::notifyTickets, Notification.REQUEST, "/portal/requests/" + requestId));
    }

    /** The management wrote to the requester or asked a question (requirements 059 and 145). */
    void requestReplied(long contactId, long requestId) {
        notify(Set.of(contactId), requestId, new Occasion(NotificationKind.PORTAL_REPLY, "portal_request",
                Account::notifyReplies, Notification.REPLY, "/portal/requests/" + requestId));
    }

    /**
     * Documents were sent to the portal (requirement 092): the recipients with an account who want document notices
     * get the email without its content; returns the contacts notified.
     */
    Set<Long> dispatched(long dispatchId, Set<Long> contactIds) {
        return notify(contactIds, dispatchId, new Occasion(NotificationKind.PORTAL_DOCUMENT, "document_dispatch",
                Account::notifyDocuments, Notification.DOCUMENT, "/portal/documents"));
    }

    private Set<Long> notify(Set<Long> contactIds, long sourceId, Occasion occasion) {
        Set<Long> notified = new HashSet<>();
        if (contactIds.isEmpty()) {
            return notified;
        }
        Long actor = TenantContext.currentPortalAccount().isPresent()
                ? TenantContext.currentPortalAccount().getAsLong() : null;
        List<Account> recipients = accounts.activeOf(contactIds).stream()
                .filter(account -> !Long.valueOf(account.id()).equals(actor)).toList();
        if (recipients.isEmpty()) {
            return notified;
        }
        // The bell shows every occasion, whatever the email switches say.
        bell.notifyPortal(occasion.bellKind(), occasion.recordTable(), sourceId, Map.of(),
                recipients.stream().map(Account::id).toList());
        for (Account account : recipients.stream().filter(occasion.wanted()).toList()) {
            String email = contacts.email(account.contactId()).filter(e -> !e.isBlank())
                    .orElse(account.loginEmail());
            if (email != null && !email.isBlank()) {
                queue(new Pending(account.contactId(), email, occasion.email(), occasion.path(), sourceId));
                notified.add(account.contactId());
            }
        }
        return notified;
    }

    /** An email waiting for the end of the transaction. */
    private record Pending(long contactId, String email, Notification kind, String path, long sourceId) {

        @Override
        public String toString() {
            return "Pending[contactId=" + contactId + ", kind=" + kind + ", redacted]";
        }
    }

    /**
     * Collects the emails of the transaction and sends them before the commit, one per person; outside a transaction
     * each is sent at once.
     */
    private void queue(Pending pending) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(List.of(pending));
            return;
        }
        @SuppressWarnings("unchecked")
        Map<Long, List<Pending>> buffer = (Map<Long, List<Pending>>) TransactionSynchronizationManager.getResource(this);
        if (buffer == null) {
            Map<Long, List<Pending>> created = new LinkedHashMap<>();
            TransactionSynchronizationManager.bindResource(this, created);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    created.values().forEach(PortalNotifications.this::send);
                }

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(PortalNotifications.this);
                }
            });
            buffer = created;
        }
        buffer.computeIfAbsent(pending.contactId(), id -> new ArrayList<>()).add(pending);
    }

    private void send(List<Pending> forOnePerson) {
        Pending first = forOnePerson.getFirst();
        // Each recipient in the correspondence language (requirement 057).
        Language language = languages.forContact(first.contactId());
        String organization = organizations.name(TenantContext.currentTenant().orElseThrow());
        RenderedEmail email = forOnePerson.size() == 1
                ? emailTemplates.portalNotification(first.kind(), organization, publicUrl + first.path(),
                        language.locale())
                : emailTemplates.portalBundle(forOnePerson.size(), organization, publicUrl + "/portal",
                        language.locale());
        DocumentLanguage.run(language, () -> emails.toAddress(EmailSource.PORTAL, first.sourceId(), first.email(),
                email.subject(), email.text()));
    }
}
