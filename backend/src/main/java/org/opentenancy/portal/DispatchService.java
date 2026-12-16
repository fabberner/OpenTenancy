package org.opentenancy.portal;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.contacts.SelectionList;
import org.opentenancy.documents.PortalDocuments;
import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.portal.DispatchRepository.Candidate;
import org.opentenancy.portal.DispatchRepository.Dispatch;
import org.opentenancy.portal.DispatchRepository.DispatchDocument;
import org.opentenancy.portal.DispatchRepository.Filter;
import org.opentenancy.portal.DispatchRepository.PortalDispatch;
import org.opentenancy.portal.DispatchRepository.Recipient;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Documents sent to tenants and owners in the portals (requirement 092, decisions 267 and 273-276). Recipients are
 * fixed when sending; each sees only the dispatches addressed to their own contact, and only until it is withdrawn.
 */
@Service
@Transactional
class DispatchService {

    static final int MAX_DOCUMENTS = 50;
    static final int MAX_RECIPIENTS = 500;
    static final int MAX_TAGS = 10;
    static final int SUBJECT_MAX = 200;
    static final int NOTE_MAX = 2000;

    private final DispatchRepository dispatches;
    private final PortalLeaseQuery leases;
    private final PortalOwnershipQuery ownerships;
    private final PortalNotifications notifications;
    private final PortalDocuments documents;
    private final Clock clock;

    DispatchService(DispatchRepository dispatches, PortalLeaseQuery leases, PortalOwnershipQuery ownerships,
            PortalNotifications notifications, PortalDocuments documents, Clock clock) {
        this.dispatches = dispatches;
        this.leases = leases;
        this.ownerships = ownerships;
        this.notifications = notifications;
        this.documents = documents;
        this.clock = clock;
    }

    /**
     * Who gets a dispatch: single contacts, the tenants of leases, all current tenants of a property (optionally only
     * of some units) and all current owners of a property; combined without duplicates.
     */
    record RecipientChoice(List<Long> contactIds, List<Long> leaseIds, Long tenantsOfPropertyId, List<Long> unitIds,
            Long ownersOfPropertyId) {

        RecipientChoice {
            contactIds = contactIds == null ? List.of() : List.copyOf(contactIds);
            leaseIds = leaseIds == null ? List.of() : List.copyOf(leaseIds);
            unitIds = unitIds == null ? List.of() : List.copyOf(unitIds);
        }
    }

    record NewDispatch(Long propertyId, String subject, String note, List<String> tags, List<Long> documentIds,
            RecipientChoice recipients) {

        @Override
        public String toString() {
            return "NewDispatch[redacted]";
        }
    }

    record Details(Dispatch dispatch, List<DispatchDocument> documents, List<Recipient> recipients) {
    }

    record PortalDispatchDetails(PortalDispatch dispatch, List<DispatchDocument> documents) {
    }

    /** The contacts a choice resolves to, for the preview of the dialog. */
    @Transactional(readOnly = true)
    List<Candidate> candidates(RecipientChoice choice) {
        return dispatches.candidates(resolve(choice).keySet());
    }

    long send(NewDispatch request) {
        String subject = request.subject() == null ? "" : request.subject().strip();
        if (subject.isEmpty() || subject.length() > SUBJECT_MAX) {
            throw new FieldValidationException("subject", subject.isEmpty() ? "NotBlank" : "Size");
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
        if (note != null && note.length() > NOTE_MAX) {
            throw new FieldValidationException("note", "Size");
        }
        List<String> tags = tags(request.tags());
        List<Long> documentIds = request.documentIds() == null ? List.of()
                : new ArrayList<>(new LinkedHashSet<>(request.documentIds()));
        if (documentIds.isEmpty() || documentIds.size() > MAX_DOCUMENTS) {
            throw new FieldValidationException("documentIds", "Size");
        }
        if (!dispatches.existingDocuments(documentIds).containsAll(documentIds)) {
            throw new FieldValidationException("documentIds", "NotFound");
        }
        if (request.propertyId() != null && !dispatches.propertyExists(request.propertyId())) {
            throw new FieldValidationException("propertyId", "NotFound");
        }
        Map<Long, Long> recipients = resolve(request.recipients());
        // Only contacts of the organization (row-level security) count.
        Set<Long> known = new LinkedHashSet<>();
        dispatches.candidates(recipients.keySet()).forEach(c -> known.add(c.contactId()));
        if (known.isEmpty() || known.size() > MAX_RECIPIENTS) {
            throw new FieldValidationException("recipients", "Size");
        }

        Instant now = clock.instant();
        Long propertyId = request.propertyId() != null ? request.propertyId() : propertyOf(request.recipients());
        long id = dispatches.insert(propertyId, subject, note, tags, documentIds.size(), now,
                TenantContext.currentUser().isPresent() ? TenantContext.currentUser().getAsLong() : null);
        dispatches.insertDocuments(id, documentIds);
        for (Long contactId : known) {
            dispatches.insertRecipient(id, contactId, recipients.get(contactId));
        }
        dispatches.markNotified(id, notifications.dispatched(id, known), now);
        return id;
    }

    @Transactional(readOnly = true)
    PageResponse<Dispatch> list(Filter filter, PageQuery query) {
        return dispatches.list(filter, query);
    }

    @Transactional(readOnly = true)
    Details get(long id) {
        Dispatch dispatch = dispatches.find(id).orElseThrow(PortalScope::notFound);
        return new Details(dispatch, dispatches.documents(id), dispatches.recipients(id));
    }

    /** Hides the dispatch in the portal at once; it stays listed as withdrawn with its read times. */
    Details withdraw(long id, int version) {
        Dispatch dispatch = dispatches.find(id).orElseThrow(PortalScope::notFound);
        if (dispatch.withdrawn()) {
            throw new ConflictException(ProblemCodes.DISPATCH_WITHDRAWN, "The dispatch was withdrawn already.");
        }
        if (!dispatches.withdraw(id, version, clock.instant(),
                TenantContext.currentUser().isPresent() ? TenantContext.currentUser().getAsLong() : null)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    // --- Portal

    @Transactional(readOnly = true)
    PageResponse<PortalDispatchDetails> forPortal(long contactId, PageQuery query) {
        return dispatches.forContact(contactId, query)
                .map(d -> new PortalDispatchDetails(d, dispatches.documents(d.id())));
    }

    @Transactional(readOnly = true)
    int unread(long contactId) {
        return dispatches.unreadOf(contactId);
    }

    /** The first opening by the recipient is stored (decision 273). */
    void markRead(long contactId, long dispatchId) {
        if (!dispatches.visible(dispatchId, contactId)) {
            throw PortalScope.notFound();
        }
        dispatches.markRead(dispatchId, contactId, clock.instant());
    }

    /** A document of a dispatch to the contact; downloading it counts as opening the dispatch. */
    SharedContent content(long contactId, long dispatchId, long documentId) {
        if (!dispatches.visible(dispatchId, contactId) || !dispatches.contains(dispatchId, documentId)) {
            throw PortalScope.notFound();
        }
        dispatches.markRead(dispatchId, contactId, clock.instant());
        return documents.dispatchedContent(documentId);
    }

    /** Contact → lease it was chosen by (null for single contacts and property-wide choices). */
    private Map<Long, Long> resolve(RecipientChoice choice) {
        Map<Long, Long> recipients = new LinkedHashMap<>();
        if (choice == null) {
            return recipients;
        }
        choice.contactIds().forEach(id -> recipients.putIfAbsent(id, null));
        for (Long leaseId : choice.leaseIds()) {
            leases.currentTenants(leaseId).forEach(id -> recipients.putIfAbsent(id, leaseId));
        }
        if (choice.tenantsOfPropertyId() != null) {
            long propertyId = choice.tenantsOfPropertyId();
            if (choice.unitIds().isEmpty()) {
                leases.currentTenantsOfProperty(propertyId, null).forEach(id -> recipients.putIfAbsent(id, null));
            } else {
                for (Long unitId : choice.unitIds()) {
                    leases.currentTenantsOfProperty(propertyId, unitId)
                            .forEach(id -> recipients.putIfAbsent(id, null));
                }
            }
        }
        if (choice.ownersOfPropertyId() != null) {
            ownerships.currentOwnersOfProperty(choice.ownersOfPropertyId(), LocalDate.now(clock))
                    .forEach(id -> recipients.putIfAbsent(id, null));
        }
        return recipients;
    }

    /** The property of the dispatch for the filter of the list, when the choice names exactly one. */
    private Long propertyOf(RecipientChoice choice) {
        if (choice == null) {
            return null;
        }
        Set<Long> properties = new LinkedHashSet<>();
        if (choice.tenantsOfPropertyId() != null) {
            properties.add(choice.tenantsOfPropertyId());
        }
        if (choice.ownersOfPropertyId() != null) {
            properties.add(choice.ownersOfPropertyId());
        }
        choice.leaseIds().forEach(leaseId -> dispatches.propertyOfLease(leaseId).ifPresent(properties::add));
        return properties.size() == 1 ? properties.iterator().next() : null;
    }

    private static List<String> tags(List<String> requested) {
        if (requested == null) {
            return List.of();
        }
        List<String> tags = new ArrayList<>(new LinkedHashSet<>(requested.stream()
                .map(t -> t == null ? "" : t.strip()).toList()));
        if (tags.size() > MAX_TAGS) {
            throw new FieldValidationException("tags", "Size");
        }
        if (!tags.stream().allMatch(SelectionList::isTag)) {
            throw new FieldValidationException("tags", "Pattern");
        }
        return tags;
    }
}
