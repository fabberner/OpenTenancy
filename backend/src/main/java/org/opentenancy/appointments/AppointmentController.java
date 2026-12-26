package org.opentenancy.appointments;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.opentenancy.appointments.AppointmentRepository.Appointment;
import org.opentenancy.appointments.AppointmentRepository.AppointmentData;
import org.opentenancy.appointments.AppointmentRepository.Links;
import org.opentenancy.appointments.AppointmentRepository.Offer;
import org.opentenancy.appointments.AppointmentRepository.OfferStatus;
import org.opentenancy.appointments.AppointmentRepository.Status;
import org.opentenancy.appointments.AppointmentService.DayItem;
import org.opentenancy.appointments.AppointmentService.Participants;
import org.opentenancy.appointments.AppointmentService.Saved;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.security.RequestLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Appointments, the calendar, offers of slots and the personal feed (requirement 177, decisions 482–487). */
@RestController
@Tag(name = "Appointments")
class AppointmentController {

    /** The feed is fetched by calendar apps every few minutes at most; more is refused. */
    private static final int FEED_REQUESTS_PER_HOUR = 120;

    private final AppointmentService service;
    private final AppointmentOffers offers;
    private final RequestLimiter feedLimiter;

    AppointmentController(AppointmentService service, AppointmentOffers offers, Clock clock) {
        this.service = service;
        this.offers = offers;
        this.feedLimiter = new RequestLimiter(FEED_REQUESTS_PER_HOUR, Duration.ofHours(1), clock);
    }

    record AppointmentRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            Boolean allDay,
            @Size(max = 300) String place,
            @Size(max = 2000) String note,
            Long propertyId, Long unitId, Long leaseId, Long ticketId, Long inspectionId, Long handoverProtocolId,
            Long portalRequestId,
            List<@NotNull Long> userIds,
            List<@NotNull Long> contactIds,
            @Schema(description = "Email an invitation with .ics to the contacts (default true)") Boolean invite,
            @Schema(description = "Required for updates") Integer version) {

        AppointmentData data() {
            return new AppointmentData(title.strip(), startsAt, endsAt, Boolean.TRUE.equals(allDay), blank(place),
                    blank(note), new Links(propertyId, unitId, leaseId, ticketId, inspectionId, handoverProtocolId,
                    portalRequestId));
        }

        Participants participants() {
            return new Participants(userIds == null ? List.of() : userIds.stream().distinct().toList(),
                    contactIds == null ? List.of() : contactIds.stream().distinct().toList(),
                    !Boolean.FALSE.equals(invite));
        }

        @Override
        public String toString() {
            return "AppointmentRequest[redacted]";
        }
    }

    record ParticipantResponse(Long userId, Long contactId, String name,
            @Schema(description = "Contacts: invitation sent") Instant invitedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasEmail) {
    }

    record AppointmentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean allDay,
            String place, String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            Long propertyId, String propertyName, Long unitId, Long leaseId, Long ticketId, Long inspectionId,
            Long handoverProtocolId, Long portalRequestId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ParticipantResponse> participants,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static AppointmentResponse of(Appointment a) {
            AppointmentData d = a.data();
            Links l = d.links();
            return new AppointmentResponse(a.id(), d.title(), d.startsAt(), d.endsAt(), d.allDay(), d.place(),
                    d.note(), a.status(), l.propertyId(), a.propertyName(), l.unitId(), l.leaseId(), l.ticketId(),
                    l.inspectionId(), l.handoverProtocolId(), l.portalRequestId(), a.participants().stream()
                            .map(p -> new ParticipantResponse(p.userId(), p.contactId(), p.name(), p.invitedAt(),
                                    p.email() != null && !p.email().isBlank())).toList(), a.version());
        }

        @Override
        public String toString() {
            return "AppointmentResponse[id=" + id + ", redacted]";
        }
    }

    record SavedResponse(@Schema(requiredMode = RequiredMode.REQUIRED) AppointmentResponse appointment,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Contacts without email address")
            List<String> notInvited) {

        static SavedResponse of(Saved saved) {
            return new SavedResponse(AppointmentResponse.of(saved.appointment()), saved.notInvited());
        }
    }

    record DayItemResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate day,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject, String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String key) {
    }

    record CalendarResponse(@Schema(requiredMode = RequiredMode.REQUIRED) List<AppointmentResponse> appointments,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DayItemResponse> days) {
    }

    record VersionRequest(@NotNull Integer version) {
    }

    record SlotRequest(@NotNull Instant startsAt, @NotNull Instant endsAt) {
    }

    record OfferRequest(@NotNull Long leaseId, @NotBlank @Size(max = 200) String title, @Size(max = 300) String place,
            @Size(max = 2000) String note, Long ticketId, Long handoverProtocolId, Long portalRequestId,
            @NotEmpty @Size(max = 10) List<@Valid @NotNull SlotRequest> slots) {
    }

    record SlotResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt,
            @Schema(description = "The appointment booked in this slot") Long appointmentId) {
    }

    record OfferResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title, String place, String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) OfferStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SlotResponse> slots) {

        static OfferResponse of(Offer o) {
            return new OfferResponse(o.id(), o.title(), o.place(), o.note(), o.status(), o.leaseId(), o.slots()
                    .stream().map(s -> new SlotResponse(s.id(), s.startsAt(), s.endsAt(), s.appointmentId()))
                    .toList());
        }
    }

    record FeedResponse(@Schema(description = "The address; shown once after renewing") String url,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean active, Instant createdAt) {
    }

    @GetMapping(ApiPaths.BASE + "/calendar")
    @Operation(operationId = "getCalendar",
            summary = "Appointments (mine or all) in the range, my due tasks and the inspections due")
    CalendarResponse calendar(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(defaultValue = "false") boolean mine, @RequestParam(required = false) Long propertyId,
            UserAuthentication authentication) {
        if (to.isBefore(from) || from.plusDays(62).isBefore(to)) {
            throw new FieldValidationException("to", "Range");
        }
        Instant start = from.atStartOfDay(IcsWriter.BERLIN).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(IcsWriter.BERLIN).toInstant();
        List<AppointmentResponse> appointments = service.between(start, end, mine ? authentication.userId() : null,
                propertyId).stream().map(AppointmentResponse::of).toList();
        List<DayItem> days = service.dayItems(authentication.userId(), from, to, propertyId);
        return new CalendarResponse(appointments, days.stream().map(d -> new DayItemResponse(d.kind(), d.day(),
                d.subject() == null ? "" : d.subject(), d.propertyName(), d.key())).toList());
    }

    /** Requirement 216: the delete confirmation of an object names its upcoming appointments. */
    @GetMapping(ApiPaths.BASE + "/appointments/upcoming")
    @Operation(operationId = "listUpcomingAppointments",
            summary = "The planned appointments of one object from now on; exactly one parameter")
    List<AppointmentResponse> upcoming(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId, @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long inspectionId,
            @RequestParam(required = false) Long handoverProtocolId) {
        long given = Stream.of(propertyId, unitId, leaseId, inspectionId, handoverProtocolId)
                .filter(Objects::nonNull).count();
        if (given != 1) {
            throw new FieldValidationException("objectId", "ExactlyOne");
        }
        return service.upcoming(new Links(propertyId, unitId, leaseId, null, inspectionId, handoverProtocolId, null))
                .stream().map(AppointmentResponse::of).toList();
    }

    @GetMapping(ApiPaths.BASE + "/appointments/{id}")
    @Operation(operationId = "getAppointment", summary = "An appointment with its participants")
    AppointmentResponse get(@PathVariable long id) {
        return AppointmentResponse.of(service.get(id));
    }

    @PostMapping(ApiPaths.BASE + "/appointments")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "createAppointment", summary = "Plan an appointment; contacts are invited by email")
    ResponseEntity<SavedResponse> create(@Valid @RequestBody AppointmentRequest request) {
        Saved saved = service.create(request.data(), request.participants());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/appointments/" + saved.appointment().id()))
                .body(SavedResponse.of(saved));
    }

    @PutMapping(ApiPaths.BASE + "/appointments/{id}")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "updateAppointment",
            summary = "Change an appointment; a new time or place sends an update to the invited contacts")
    SavedResponse update(@PathVariable long id, @Valid @RequestBody AppointmentRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return SavedResponse.of(service.update(id, request.version(), request.data(), request.participants()));
    }

    @PostMapping(ApiPaths.BASE + "/appointments/{id}/cancellation")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "cancelAppointment", summary = "Cancel an appointment; the invited contacts are told")
    AppointmentResponse cancel(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return AppointmentResponse.of(service.cancel(id, request.version()));
    }

    @PostMapping(ApiPaths.BASE + "/appointment-offers")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "offerAppointments", summary = "Offer time slots to the tenants of a lease")
    ResponseEntity<OfferResponse> offer(@Valid @RequestBody OfferRequest request,
            UserAuthentication authentication) {
        long id = offers.offer(request.leaseId(), request.title().strip(), blank(request.place()),
                blank(request.note()), new Links(null, null, request.leaseId(), request.ticketId(), null,
                        request.handoverProtocolId(), request.portalRequestId()),
                request.slots().stream().map(s -> new AppointmentOffers.SlotTime(s.startsAt(), s.endsAt())).toList(),
                authentication.userId());
        Offer offer = offers.ofLease(request.leaseId()).stream().filter(o -> o.id() == id).findFirst().orElseThrow();
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/appointment-offers/" + id))
                .body(OfferResponse.of(offer));
    }

    @GetMapping(ApiPaths.BASE + "/leases/{leaseId}/appointment-offers")
    @Operation(operationId = "listLeaseAppointmentOffers", summary = "Offers of time slots to the lease")
    List<OfferResponse> leaseOffers(@PathVariable long leaseId) {
        return offers.ofLease(leaseId).stream().map(OfferResponse::of).toList();
    }

    @PostMapping(ApiPaths.BASE + "/appointment-offers/{id}/withdrawal")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "withdrawAppointmentOffer", summary = "Withdraw an open offer")
    ResponseEntity<Void> withdraw(@PathVariable long id) {
        offers.withdraw(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(ApiPaths.BASE + "/calendar/feed")
    @Operation(operationId = "getCalendarFeed", summary = "Whether the current user has a feed address")
    FeedResponse feed(UserAuthentication authentication) {
        var created = service.feedCreated(authentication.userId());
        return new FeedResponse(null, created.isPresent(), created.orElse(null));
    }

    @PostMapping(ApiPaths.BASE + "/calendar/feed")
    @Operation(operationId = "renewCalendarFeed",
            summary = "Create or renew the feed address of the current user; the old one stops working")
    FeedResponse renewFeed(UserAuthentication authentication) {
        String url = service.renewFeed(authentication.userId());
        return new FeedResponse(url, true, service.feedCreated(authentication.userId()).orElse(null));
    }

    @DeleteMapping(ApiPaths.BASE + "/calendar/feed")
    @Operation(operationId = "deleteCalendarFeed", summary = "Remove the feed address of the current user")
    ResponseEntity<Void> deleteFeed(UserAuthentication authentication) {
        service.deleteFeed(authentication.userId());
        return ResponseEntity.noContent().build();
    }

    /** ADR-052: no login; unknown or renewed tokens answer 404, too many requests 429. */
    @GetMapping(path = ApiPaths.BASE + "/calendar/feed/{token}.ics", produces = "text/calendar")
    @Operation(operationId = "downloadCalendarFeed", summary = "The personal calendar feed (no login, secret address)")
    ResponseEntity<String> feedFile(@PathVariable String token) {
        // Before counting: only what can be a token may take a place in the limiter.
        if (!AppointmentService.isFeedToken(token)) {
            return ResponseEntity.notFound().build();
        }
        if (!feedLimiter.allow(token)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return service.feed(token)
                .map(ics -> ResponseEntity.ok().contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
                        .body(ics))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
