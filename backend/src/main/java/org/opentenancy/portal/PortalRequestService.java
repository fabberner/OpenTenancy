package org.opentenancy.portal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.contacts.PortalContactQuery;
import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.documents.RequestAttachments.Attachment;
import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.portal.PortalRequestRepository.Filter;
import org.opentenancy.portal.PortalRequestRepository.Message;
import org.opentenancy.portal.PortalRequestRepository.StoredRequest;
import org.opentenancy.portal.PortalScope.Scope;
import org.opentenancy.property.PortalOwnershipQuery.PortalOwnership;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.opentenancy.tenancy.LeaseStatus;
import org.opentenancy.tenancy.PortalLeaseQuery.PortalLease;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.opentenancy.tickets.RequestTasks;
import org.opentenancy.tickets.RequestTasks.FollowUp;
import org.opentenancy.tickets.RequestTasks.FollowUpTask;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Requests from the portal (requirement 059, ADR-029, decisions 168-172): submitting, messages, withdrawing and the
 * decision by the management. The type's handler checks the data and carries out the approval.
 */
@Service
class PortalRequestService {

    /** Requests per contact and day (decision 172). */
    static final int MAX_PER_DAY = 10;
    /** Owners may still ask about an ownership that ended up to six months ago (requirement 059). */
    private static final int OWNERSHIP_GRACE_MONTHS = 6;
    private static final int MAX_TEXT = 4000;

    private final PortalRequestRepository requests;
    private final Map<RequestType, RequestTypeHandler> handlers = new EnumMap<>(RequestType.class);
    private final PortalScope scopes;
    private final PortalLeaseQuery leases;
    private final PortalContactQuery contacts;
    private final RequestTasks tasks;
    private final RequestAttachments attachments;
    private final RequestNotifications staff;
    private final PortalNotifications notifications;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    PortalRequestService(PortalRequestRepository requests, List<RequestTypeHandler> handlers, PortalScope scopes,
            PortalLeaseQuery leases, PortalContactQuery contacts, RequestTasks tasks, RequestAttachments attachments,
            PortalNotifications notifications, Jurisdictions jurisdictions, Clock clock, RequestNotifications staff) {
        this.staff = staff;
        this.requests = requests;
        handlers.forEach(h -> this.handlers.put(h.type(), h));
        this.scopes = scopes;
        this.leases = leases;
        this.contacts = contacts;
        this.tasks = tasks;
        this.attachments = attachments;
        this.notifications = notifications;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /** A request with what the viewer may see of it. */
    record RequestView(StoredRequest request, List<Message> messages, List<Attachment> attachments,
            boolean mine, boolean legalDeclaration, List<FollowUpTask> followUps) {
    }

    /** A request of the staff list with the number of its open follow-up tasks (requirement 151). */
    record Listed(StoredRequest request, int openTasks) {
    }

    // Portal

    /** The types the portal user may use (decision 168). */
    @Transactional(readOnly = true)
    List<RequestType> types(PortalAuthentication authentication) {
        Scope scope = scopes.of(authentication);
        Requester requester = requester(scope);
        // The landlord confirmation follows § 19 BMG: only with a lease in Germany (decision 204).
        boolean registration = scope.leaseIds().stream()
                .anyMatch(id -> jurisdictions.ofLease(id).covers(LegalArea.REGISTRATION));
        return handlers.values().stream().filter(h -> h.allowedFor(requester))
                .filter(h -> h.type() != RequestType.LANDLORD_CONFIRMATION || registration)
                .map(RequestTypeHandler::type).sorted().toList();
    }

    @Transactional
    RequestView submit(PortalAuthentication authentication, RequestType type, Long leaseId, Long propertyId,
            Long unitId, JsonNode payload) {
        Scope scope = scopes.of(authentication);
        Requester requester = requester(scope);
        RequestTypeHandler handler = Optional.ofNullable(handlers.get(type)).filter(h -> h.allowedFor(requester))
                .orElseThrow(PortalRequestService::notAvailable);
        RequestObject object = object(scope, type, leaseId, propertyId, unitId);
        Instant now = clock.instant();
        if (requests.countSince(scope.contactId(), now.minus(Duration.ofDays(1))) >= MAX_PER_DAY) {
            throw new ConflictException(ProblemCodes.PORTAL_LIMIT, "At most 10 requests per day.");
        }
        if (type.onePerLease() && object.leaseId() != null && requests.openOfType(type, object.leaseId())) {
            throw new ConflictException(ProblemCodes.REQUEST_ALREADY_OPEN,
                    "The lease already has an open request of this type.");
        }
        JsonNode stored = handler.validate(requester, object, payload);
        long id = requests.insert(type, scope.contactId(), scope.portalAccountId(), object, stored, now);
        tasks.open(id, contacts.displayName(scope.contactId()).orElse(""), object.propertyId(), object.leaseId(),
                scope.contactId());
        staff.submitted(id, object.propertyId());
        return view(scope, id);
    }

    /** A photo of a reported meter reading. */
    record Photo(String fileName, byte[] content) {

        @Override
        public String toString() {
            return "Photo[redacted]";
        }
    }

    /**
     * Meter readings of a lease with one photo per reading (requirement 060, decision 180): the request is created, the
     * photos are stored as its attachments and linked to their readings.
     */
    @Transactional
    RequestView submitReadings(PortalAuthentication authentication, Long leaseId, JsonNode payload,
            List<Photo> photos) {
        JsonNode readings = payload == null ? null : payload.get("readings");
        if (readings == null || !readings.isArray() || readings.size() != photos.size()) {
            throw new FieldValidationException("photos", "PhotoPerReading");
        }
        RequestView created = submit(authentication, RequestType.METER_READING, leaseId, null, null, payload);
        long id = created.request().id();
        ObjectNode stored = (ObjectNode) created.request().payload().deepCopy();
        ArrayNode list = (ArrayNode) stored.get("readings");
        for (int i = 0; i < photos.size(); i++) {
            Attachment photo = attachments.store(id, photos.get(i).fileName(), photos.get(i).content());
            ((ObjectNode) list.get(i)).put("photoDocumentId", photo.id());
        }
        requests.updatePayload(id, stored);
        return view(scopes.of(authentication), id);
    }

    @Transactional(readOnly = true)
    List<StoredRequest> listOwn(PortalAuthentication authentication) {
        Scope scope = scopes.of(authentication);
        return requests.forPortal(scope.contactId(), scope.leaseIds());
    }

    @Transactional(readOnly = true)
    RequestView getOwn(PortalAuthentication authentication, long id) {
        return view(scopes.of(authentication), id);
    }

    @Transactional
    RequestView withdraw(PortalAuthentication authentication, long id, int version) {
        Scope scope = scopes.of(authentication);
        StoredRequest request = requireMine(scope, id);
        requireOpen(request);
        if (!requests.setStatus(id, version, RequestStatus.WITHDRAWN)) {
            throw new ConcurrentModificationException();
        }
        tasks.close(id, null);
        return view(scope, id);
    }

    /** A message of the requester; it answers an open question. */
    @Transactional
    RequestView reply(PortalAuthentication authentication, long id, String text) {
        Scope scope = scopes.of(authentication);
        StoredRequest request = visible(scope, id);
        requireOpen(request);
        requests.insertMessage(id, text(text), false, false, scope.portalAccountId());
        staff.replied(id, request.object() == null ? null : request.object().propertyId());
        RequestStatus next = request.status().answered();
        if (next != request.status()) {
            requests.setStatus(id, request.version(), next);
        }
        return view(scope, id);
    }

    @Transactional
    Attachment attach(PortalAuthentication authentication, long id, String fileName, byte[] content) {
        Scope scope = scopes.of(authentication);
        requireOpen(requireMine(scope, id));
        return attachments.store(id, fileName, content);
    }

    @Transactional(readOnly = true)
    SharedContent attachment(PortalAuthentication authentication, long id, long documentId) {
        visible(scopes.of(authentication), id);
        return attachments.content(id, documentId);
    }

    // Staff

    @Transactional(readOnly = true)
    PageResponse<Listed> list(Filter filter, PageQuery query) {
        PageResponse<StoredRequest> page = requests.list(filter, query);
        Map<Long, Integer> open = tasks.openFollowUps(page.items().stream().map(StoredRequest::id).toList());
        return page.map(r -> new Listed(r, open.getOrDefault(r.id(), 0)));
    }

    @Transactional(readOnly = true)
    int countOpen() {
        return requests.countOpen();
    }

    @Transactional(readOnly = true)
    RequestView get(long id) {
        StoredRequest request = find(id);
        return new RequestView(request, requests.messages(id, true, request.contactName()), attachments.of(id),
                false, handler(request).legalDeclaration(), tasks.followUpsOf(id));
    }

    /** A staff member who decides requests opened it: "submitted" becomes "in review". */
    @Transactional
    RequestView review(long id) {
        StoredRequest request = find(id);
        RequestStatus next = request.status().reviewed();
        if (next != request.status()) {
            requests.setStatus(id, request.version(), next);
        }
        return get(id);
    }

    /** A message to the requester, a question (the requester has to answer) or an internal note. */
    @Transactional
    RequestView message(long id, String text, boolean internal, boolean question) {
        StoredRequest request = find(id);
        requireOpen(request);
        requests.insertMessage(id, text(text), internal, question && !internal, null);
        // Requirement 144: colleagues learn of the message; the author is skipped.
        staff.replied(id, request.object() == null ? null : request.object().propertyId());
        if (question && !internal) {
            requests.setStatus(id, request.version(), request.status().asked());
        }
        if (!internal) {
            notifications.requestReplied(request.contactId(), id);
        }
        return get(id);
    }

    @Transactional
    RequestView decide(long id, int version, boolean approve, String answer, JsonNode decision, long userId,
            boolean mayDecideLegal, List<FollowUp> followUps) {
        StoredRequest request = find(id);
        RequestTypeHandler handler = handler(request);
        if (handler.legalDeclaration() && !mayDecideLegal) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        requireOpen(request);
        if (request.version() != version) {
            throw new ConcurrentModificationException();
        }
        String cleanAnswer = answer == null || answer.isBlank() ? null : answer.strip();
        if (!approve && cleanAnswer == null) {
            throw new FieldValidationException("answer", "NotBlank");
        }
        if (cleanAnswer != null && cleanAnswer.length() > MAX_TEXT) {
            throw new FieldValidationException("answer", "Size");
        }
        RequestResult result;
        if (approve) {
            result = handler.approve(new Approval(id, request.contactId(), request.object(), request.payload(),
                    decision, userId));
        } else {
            ObjectNode rejection = decision instanceof ObjectNode node ? node.deepCopy()
                    : tools.jackson.databind.node.JsonNodeFactory.instance.objectNode();
            rejection.put("answer", cleanAnswer);
            result = handler.reject(new Approval(id, request.contactId(), request.object(), request.payload(),
                    rejection, userId));
        }
        boolean decided = requests.decide(id, version, approve ? RequestStatus.APPROVED : RequestStatus.REJECTED,
                userId, clock.instant(), cleanAnswer, result == null ? null : result.type(),
                result == null ? null : result.id());
        if (!decided) {
            throw new ConcurrentModificationException();
        }
        tasks.close(id, userId);
        // What has to happen next (requirement 151, decision 400): the request stays in progress until these are done.
        if (approve && !followUps.isEmpty()) {
            tasks.followUps(id, followUps, request.object().propertyId(), request.object().leaseId(),
                    request.contactId());
        }
        notifications.requestChanged(request.contactId(), id);
        return get(id);
    }

    /** Result of approving several requests at once. */
    record BulkResult(int approved, int skipped) {
    }

    /**
     * "Approve all plausible" (requirement 060, decision 182): open meter reading requests whose readings are all
     * without warning are approved as reported; the others are skipped.
     */
    @Transactional
    BulkResult approvePlausible(List<Long> ids, long userId) {
        int approved = 0;
        for (long id : ids) {
            StoredRequest request = requests.find(id).orElse(null);
            if (request == null || request.type() != RequestType.METER_READING || !request.status().open()
                    || !plausible(request.payload())) {
                continue;
            }
            decide(id, request.version(), true, null, null, userId, false, List.of());
            approved++;
        }
        return new BulkResult(approved, ids.size() - approved);
    }

    private static boolean plausible(JsonNode payload) {
        JsonNode readings = payload.get("readings");
        if (readings == null) {
            return false;
        }
        for (JsonNode reading : readings) {
            String level = reading.has("level") ? reading.get("level").asString() : "";
            if ("HIGH".equals(level) || "LOW".equals(level)) {
                return false;
            }
        }
        return true;
    }

    @Transactional(readOnly = true)
    SharedContent staffAttachment(long id, long documentId) {
        find(id);
        return attachments.content(id, documentId);
    }

    // Rules

    private RequestView view(Scope scope, long id) {
        StoredRequest request = visible(scope, id);
        return new RequestView(request, requests.messages(id, false, request.contactName()), attachments.of(id),
                request.contactId() == scope.contactId(), false, List.of());
    }

    /** The requester's own request, or a shared type of one of their leases (requirement 061). */
    private StoredRequest visible(Scope scope, long id) {
        return requests.find(id)
                .filter(r -> r.contactId() == scope.contactId() || (r.type().sharedWithCoTenants()
                        && r.object().leaseId() != null && scope.leaseIds().contains(r.object().leaseId())))
                .orElseThrow(PortalScope::notFound);
    }

    private StoredRequest requireMine(Scope scope, long id) {
        StoredRequest request = visible(scope, id);
        if (request.contactId() != scope.contactId()) {
            throw PortalScope.notFound();
        }
        return request;
    }

    /**
     * The object of a new request: a lease of the tenant (current or future; any of their leases for "other" and
     * contact changes), else a property or unit of the owner, else the first current lease or ownership.
     */
    private RequestObject object(Scope scope, RequestType type, Long leaseId, Long propertyId, Long unitId) {
        boolean anyLease = type == RequestType.OTHER || type == RequestType.CONTACT_CHANGE;
        if (leaseId != null) {
            scope.requireLease(leaseId);
            PortalLease lease = leases.leases(List.of(leaseId)).getFirst();
            if (!anyLease && !current(lease)) {
                throw notAvailable();
            }
            return new RequestObject(lease.propertyId(), lease.units().size() == 1
                    ? lease.units().getFirst().unitId() : null, lease.id());
        }
        LocalDate cutoff = LocalDate.now(clock).minusMonths(OWNERSHIP_GRACE_MONTHS);
        List<PortalOwnership> ownerships = scope.ownerships().stream()
                .filter(o -> o.validTo() == null || !o.validTo().isBefore(cutoff)).toList();
        if (propertyId != null || unitId != null) {
            PortalOwnership own = ownerships.stream()
                    .filter(o -> unitId != null ? unitId.equals(o.unitId())
                            : o.unitId() == null && propertyId.equals(o.propertyId()))
                    .findFirst().orElseThrow(PortalScope::notFound);
            return new RequestObject(own.propertyId(), own.unitId(), null);
        }
        Optional<PortalLease> first = scope.leaseIds().isEmpty() ? Optional.empty()
                : leases.leases(scope.leaseIds()).stream().filter(l -> anyLease || current(l)).findFirst();
        if (first.isPresent()) {
            PortalLease lease = first.get();
            return new RequestObject(lease.propertyId(), lease.units().size() == 1
                    ? lease.units().getFirst().unitId() : null, lease.id());
        }
        return ownerships.stream().findFirst()
                .map(o -> new RequestObject(o.propertyId(), o.unitId(), null))
                .orElseThrow(PortalRequestService::notAvailable);
    }

    private static boolean current(PortalLease lease) {
        return lease.status() == LeaseStatus.ACTIVE || lease.status() == LeaseStatus.FUTURE
                || lease.status() == LeaseStatus.TERMINATED;
    }

    private Requester requester(Scope scope) {
        return new Requester(scope.contactId(), !scope.leaseIds().isEmpty(), !scope.ownerships().isEmpty());
    }

    private StoredRequest find(long id) {
        return requests.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private RequestTypeHandler handler(StoredRequest request) {
        return Optional.ofNullable(handlers.get(request.type()))
                .orElseThrow(() -> new IllegalStateException("No handler for " + request.type()));
    }

    private static void requireOpen(StoredRequest request) {
        if (!request.status().open()) {
            throw new ConflictException(ProblemCodes.REQUEST_CLOSED, "The request is decided or withdrawn.");
        }
    }

    private static String text(String text) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty()) {
            throw new FieldValidationException("text", "NotBlank");
        }
        if (clean.length() > MAX_TEXT) {
            throw new FieldValidationException("text", "Size");
        }
        return clean;
    }

    private static ConflictException notAvailable() {
        return new ConflictException(ProblemCodes.REQUEST_TYPE_NOT_AVAILABLE,
                "This kind of request is not available here.");
    }
}
