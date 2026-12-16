package org.opentenancy.appointments;

import static org.opentenancy.jooq.Tables.APPOINTMENT;
import static org.opentenancy.jooq.Tables.APPOINTMENT_OFFER;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.appointments.AppointmentRepository.Appointment;
import org.opentenancy.appointments.AppointmentRepository.AppointmentData;
import org.opentenancy.appointments.AppointmentRepository.Links;
import org.opentenancy.appointments.AppointmentRepository.Offer;
import org.opentenancy.appointments.AppointmentRepository.OfferStatus;
import org.opentenancy.appointments.AppointmentRepository.Slot;
import org.opentenancy.appointments.AppointmentRepository.Status;
import org.opentenancy.appointments.IcsWriter.Event;
import org.opentenancy.appointments.IcsWriter.Method;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Time slots the management offers and a tenant books in the portal (requirement 177, decision 486). Public for the
 * portal module, which checks that the leases belong to the portal user.
 */
@Service
@Transactional
public class AppointmentOffers {

    /** Most slots per offer. */
    static final int MAX_SLOTS = 10;
    /** A tenant can cancel a booked appointment until this long before it. */
    static final Duration CANCEL_BEFORE = Duration.ofHours(24);

    private final AppointmentRepository appointments;
    private final NotificationService notifications;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final ApplicationEventPublisher events;
    private final MessageSource messages;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Booking notifies staff, emails the tenants and informs the portal.
    AppointmentOffers(AppointmentRepository appointments, NotificationService notifications, EmailDispatch emails,
            CorrespondenceLanguages languages, ApplicationEventPublisher events, MessageSource messages,
            Clock clock) {
        this.appointments = appointments;
        this.notifications = notifications;
        this.emails = emails;
        this.languages = languages;
        this.events = events;
        this.messages = messages;
        this.clock = clock;
    }

    /** The tenants of a lease got appointments to choose from; the portal informs them (requirement 177). */
    public record Offered(long offerId, long leaseId, List<Long> contactIds) {
    }

    /** A slot to offer. */
    record SlotTime(Instant startsAt, Instant endsAt) {
    }

    // Staff

    long offer(long leaseId, String title, String place, String note, Links links, List<SlotTime> slots,
            long staffUserId) {
        if (slots.isEmpty() || slots.size() > MAX_SLOTS) {
            throw new FieldValidationException("slots", "Size");
        }
        Instant now = clock.instant();
        for (SlotTime slot : slots) {
            if (!slot.endsAt().isAfter(slot.startsAt())) {
                throw new FieldValidationException("slots", "EndAfterStart");
            }
            if (slot.startsAt().isBefore(now)) {
                throw new FieldValidationException("slots", "NotInPast");
            }
        }
        Long propertyId = appointments.propertyOfLease(leaseId)
                .orElseThrow(() -> new FieldValidationException("leaseId", "LeaseExists"));
        long id = appointments.insertOffer(title, place, note, leaseId, propertyId, links, staffUserId);
        slots.forEach(s -> appointments.insertSlot(id, s.startsAt(), s.endsAt()));
        events.publishEvent(new Offered(id, leaseId, appointments.tenantsOf(leaseId)));
        return id;
    }

    @Transactional(readOnly = true)
    List<Offer> ofLease(long leaseId) {
        return appointments.offers(APPOINTMENT_OFFER.LEASE_ID.eq(leaseId));
    }

    void withdraw(long offerId) {
        Offer offer = appointments.offer(offerId).orElseThrow(AppointmentService::notFound);
        if (offer.status() == OfferStatus.OPEN) {
            appointments.setOfferStatus(offerId, OfferStatus.WITHDRAWN);
        }
    }

    // Portal

    /** An offer as the tenant sees it: only open slots in the future. */
    public record PortalOffer(long id, String title, String place, String note, long leaseId,
            List<PortalSlot> slots) {
    }

    public record PortalSlot(long id, Instant startsAt, Instant endsAt) {
    }

    /** A booked appointment of the tenant. */
    public record PortalAppointment(long id, String title, Instant startsAt, Instant endsAt, String place,
            boolean cancelled, boolean cancellable) {
    }

    @Transactional(readOnly = true)
    public List<PortalOffer> openOffers(Collection<Long> leaseIds) {
        Instant now = clock.instant();
        return appointments.offers(APPOINTMENT_OFFER.LEASE_ID.in(leaseIds)
                        .and(APPOINTMENT_OFFER.STATUS.eq(OfferStatus.OPEN.name()))).stream()
                .map(o -> new PortalOffer(o.id(), o.title(), o.place(), o.note(), o.leaseId(), o.slots().stream()
                        .filter(s -> s.appointmentId() == null && s.startsAt().isAfter(now))
                        .map(s -> new PortalSlot(s.id(), s.startsAt(), s.endsAt())).toList()))
                .filter(o -> !o.slots().isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public List<PortalAppointment> appointments(Collection<Long> leaseIds) {
        Instant now = clock.instant();
        return leaseIds.stream().flatMap(leaseId -> appointments.of(APPOINTMENT.LEASE_ID, leaseId).stream())
                        .filter(a -> a.data().endsAt().isAfter(now.minus(Duration.ofDays(1))))
                        .map(a -> new PortalAppointment(a.id(), a.data().title(), a.data().startsAt(),
                                a.data().endsAt(), a.data().place(), a.status() == Status.CANCELLED,
                                a.status() == Status.PLANNED && a.data().startsAt().minus(CANCEL_BEFORE).isAfter(now)))
                        .sorted(java.util.Comparator.comparing(PortalAppointment::startsAt)).toList();
    }

    /**
     * Books a slot of an open offer of one of the leases for the tenant (contact): the appointment is created, the
     * other slots are released, staff are notified and the tenants get a confirmation with .ics.
     */
    public long book(Collection<Long> leaseIds, long offerId, long slotId, long contactId) {
        appointments.lockOffer(offerId);
        Offer offer = appointments.offer(offerId).filter(o -> leaseIds.contains(o.leaseId()))
                .orElseThrow(AppointmentService::notFound);
        Slot slot = offer.slots().stream().filter(s -> s.id() == slotId).findFirst()
                .orElseThrow(AppointmentService::notFound);
        if (offer.status() != OfferStatus.OPEN || slot.appointmentId() != null
                || !slot.startsAt().isAfter(clock.instant())) {
            throw new ConflictException(ProblemCodes.SLOT_TAKEN, "This appointment is no longer available.");
        }
        long appointmentId = appointments.insert(new AppointmentData(offer.title(), slot.startsAt(), slot.endsAt(),
                false, offer.place(), offer.note(), offer.links()));
        appointments.replaceParticipants(appointmentId,
                offer.staffUserId() == null ? List.of() : List.of(offer.staffUserId()), List.of(contactId));
        appointments.bookSlot(slotId, appointmentId);
        appointments.setOfferStatus(offerId, OfferStatus.BOOKED);
        Appointment appointment = appointments.find(appointmentId).orElseThrow();
        if (offer.staffUserId() != null) {
            notifications.notify(NotificationKind.APPOINTMENT, appointmentId, Map.of("title", offer.title()),
                    List.of(offer.staffUserId()));
        }
        confirm(appointment, offer.leaseId(), "booked");
        return appointmentId;
    }

    /** The tenant cancels a booked appointment up to 24 hours before; the offer is open again. */
    public void cancel(Collection<Long> leaseIds, long appointmentId) {
        Appointment appointment = appointments.find(appointmentId)
                .filter(a -> a.data().links().leaseId() != null && leaseIds.contains(a.data().links().leaseId()))
                .orElseThrow(AppointmentService::notFound);
        if (appointment.status() != Status.PLANNED
                || !appointment.data().startsAt().minus(CANCEL_BEFORE).isAfter(clock.instant())) {
            throw new ConflictException(ProblemCodes.APPOINTMENT_CANCELLED,
                    "The appointment can no longer be cancelled in the portal.");
        }
        appointments.cancel(appointmentId, appointment.version());
        for (Offer offer : appointments.offers(APPOINTMENT_OFFER.LEASE_ID.eq(appointment.data().links().leaseId()))) {
            offer.slots().stream().filter(s -> Long.valueOf(appointmentId).equals(s.appointmentId())).findFirst()
                    .ifPresent(s -> {
                        appointments.bookSlot(s.id(), null);
                        appointments.setOfferStatus(offer.id(), OfferStatus.OPEN);
                        if (offer.staffUserId() != null) {
                            notifications.notify(NotificationKind.APPOINTMENT, appointmentId,
                                    Map.of("title", offer.title()), List.of(offer.staffUserId()));
                        }
                    });
        }
        confirm(appointments.find(appointmentId).orElseThrow(), appointment.data().links().leaseId(), "cancelled");
    }

    /** The confirmation email with .ics to the tenants of the lease; no email when none has an address. */
    private void confirm(Appointment appointment, long leaseId, String kind) {
        var language = languages.forLease(leaseId);
        Locale locale = DocumentLanguage.call(language, DocumentLanguage::locale);
        Event event = Event.timed(appointment.uid().toString(), appointment.sequence(),
                appointment.data().startsAt(), appointment.data().endsAt(), appointment.data().title(),
                appointment.data().place(), null, null);
        if (appointment.status() == Status.CANCELLED) {
            event = event.withOrganizer(null, null, List.of(), true);
        }
        String ics = IcsWriter.write(Method.PUBLISH, null, List.of(event), clock.instant());
        String subject = messages.getMessage("appointments.email." + kind + ".subject",
                new Object[] {appointment.data().title()}, locale);
        String message = messages.getMessage("appointments.email." + kind + ".message",
                new Object[] {appointment.data().title(), AppointmentService.when(appointment.data(), locale),
                    appointment.data().place() == null ? "–" : appointment.data().place()}, locale);
        try {
            DocumentLanguage.run(language, () -> emails.toLeaseWithCalendar(EmailSource.APPOINTMENT,
                    appointment.id(), leaseId, subject, message, ics));
        } catch (ConflictException _) {
            // No tenant has an email address: the portal shows the appointment anyway.
        }
    }
}
