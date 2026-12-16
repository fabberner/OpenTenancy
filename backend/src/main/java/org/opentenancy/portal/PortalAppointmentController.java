package org.opentenancy.portal;

import java.time.Instant;
import java.util.List;

import org.opentenancy.appointments.AppointmentOffers;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Appointments in the portal (requirement 177, decision 486): the slots offered to the tenant's leases, booking one,
 * the booked appointments and cancelling up to 24 hours before.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalAppointmentController {

    private final PortalScope scopes;
    private final AppointmentOffers offers;

    PortalAppointmentController(PortalScope scopes, AppointmentOffers offers) {
        this.scopes = scopes;
        this.offers = offers;
    }

    record PortalSlotResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt) {
    }

    record PortalOfferResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title, String place, String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalSlotResponse> slots) {
    }

    record PortalAppointmentResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt, String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean cancelled,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean cancellable) {
    }

    record BookingResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long appointmentId) {
    }

    @GetMapping("/appointment-offers")
    @Operation(operationId = "listPortalAppointmentOffers", summary = "Open offers of appointments to choose from")
    List<PortalOfferResponse> offers(PortalAuthentication authentication) {
        return offers.openOffers(scopes.of(authentication).leaseIds()).stream()
                .map(o -> new PortalOfferResponse(o.id(), o.title(), o.place(), o.note(), o.leaseId(), o.slots()
                        .stream().map(s -> new PortalSlotResponse(s.id(), s.startsAt(), s.endsAt())).toList()))
                .toList();
    }

    @PostMapping("/appointment-offers/{offerId}/slots/{slotId}/booking")
    @Operation(operationId = "bookPortalAppointment", summary = "Book an offered slot")
    BookingResponse book(PortalAuthentication authentication, @PathVariable long offerId,
            @PathVariable long slotId) {
        PortalScope.Scope scope = scopes.of(authentication);
        return new BookingResponse(offers.book(scope.leaseIds(), offerId, slotId, scope.contactId()));
    }

    @GetMapping("/appointments")
    @Operation(operationId = "listPortalAppointments", summary = "Booked appointments of the tenant's leases")
    List<PortalAppointmentResponse> appointments(PortalAuthentication authentication) {
        return offers.appointments(scopes.of(authentication).leaseIds()).stream()
                .map(a -> new PortalAppointmentResponse(a.id(), a.title(), a.startsAt(), a.endsAt(), a.place(),
                        a.cancelled(), a.cancellable())).toList();
    }

    @PostMapping("/appointments/{id}/cancellation")
    @Operation(operationId = "cancelPortalAppointment", summary = "Cancel a booked appointment up to 24 hours before")
    ResponseEntity<Void> cancel(PortalAuthentication authentication, @PathVariable long id) {
        offers.cancel(scopes.of(authentication).leaseIds(), id);
        return ResponseEntity.noContent().build();
    }
}
