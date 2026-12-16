package org.opentenancy.appointments;

import java.time.Instant;
import java.util.List;

import org.opentenancy.appointments.AppointmentRepository.AppointmentData;
import org.opentenancy.appointments.AppointmentRepository.Links;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appointments of tickets confirmed from a contractor's proposal (requirement 184, decision 528): in the calendar of
 * the confirming staff user, with the contractor and the tenants as contact participants invited by email.
 */
@Service
@Transactional
public class TicketAppointments {

    private final AppointmentService appointments;

    TicketAppointments(AppointmentService appointments) {
        this.appointments = appointments;
    }

    /** Creates the appointment, invites the contacts and returns the appointment ID. */
    public long create(String title, Instant startsAt, Instant endsAt, String place, long propertyId, Long unitId,
            long ticketId, List<Long> contactIds) {
        var user = TenantContext.currentUser();
        List<Long> users = user.isPresent() ? List.of(user.getAsLong()) : List.of();
        return appointments.create(new AppointmentData(title, startsAt, endsAt, false, place, null,
                        new Links(propertyId, unitId, null, ticketId, null, null, null)),
                new AppointmentService.Participants(users, contactIds, true)).appointment().id();
    }
}
