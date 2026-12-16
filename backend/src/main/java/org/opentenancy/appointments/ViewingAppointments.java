package org.opentenancy.appointments;

import java.time.Instant;
import java.util.List;

import org.opentenancy.appointments.AppointmentRepository.AppointmentData;
import org.opentenancy.appointments.AppointmentRepository.Links;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Viewing appointments of re-letting (requirement 180, decision 503): each viewing slot is an appointment of the
 * unit in the calendar of the staff user who offered it; applicants book through their link, not as participants.
 */
@Service
@Transactional
public class ViewingAppointments {

    private final AppointmentRepository appointments;

    ViewingAppointments(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    /** Creates the appointment and returns its ID. */
    public long create(String title, Instant startsAt, Instant endsAt, String place, String note, long propertyId,
            long unitId) {
        long id = appointments.insert(new AppointmentData(title, startsAt, endsAt, false, place, note,
                new Links(propertyId, unitId, null, null, null, null, null)));
        TenantContext.currentUser().ifPresent(userId -> appointments.replaceParticipants(id, List.of(userId),
                List.of()));
        return id;
    }

    /** Cancels the appointment (the viewing slot is withdrawn). */
    public void cancel(long appointmentId) {
        appointments.find(appointmentId).ifPresent(a -> appointments.cancel(appointmentId, a.version()));
    }
}
