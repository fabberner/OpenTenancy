package org.opentenancy.property;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.opentenancy.property.ReadingRequestRepository.Progress;
import org.opentenancy.property.ReadingRequestRepository.ReadingRequestView;
import org.opentenancy.property.ReadingRequestRepository.UnitProgress;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading requests (requirement 060, decision 183): the management asks the tenants of a property or building to
 * report their meter readings by a deadline, follows the progress per unit, reminds the missing ones once after the
 * deadline and closes the request.
 */
@Service
@Transactional
class ReadingRequestService {

    private final ReadingRequestRepository requests;
    private final BuildingRepository buildings;
    private final PropertyAccess access;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ReadingRequestService(ReadingRequestRepository requests, BuildingRepository buildings, PropertyAccess access,
            ApplicationEventPublisher events, Clock clock) {
        this.requests = requests;
        this.buildings = buildings;
        this.access = access;
        this.events = events;
        this.clock = clock;
    }

    /** A reading request with the progress of its units. */
    record WithProgress(ReadingRequestView request, List<UnitProgress> units) {

        long count(Progress progress) {
            return units.stream().filter(u -> u.progress() == progress).count();
        }
    }

    WithProgress create(long propertyId, Long buildingId, LocalDate readingDate, LocalDate deadline, String reason) {
        access.requireChangeable(propertyId);
        if (buildingId != null && buildings.find(propertyId, buildingId).isEmpty()) {
            throw new FieldValidationException("buildingId", "BuildingOfProperty");
        }
        if (deadline.isBefore(readingDate)) {
            throw new FieldValidationException("deadline", "NotBeforeReadingDate");
        }
        long id = requests.insert(propertyId, buildingId, readingDate, deadline, reason);
        WithProgress created = get(id);
        notify(created, false);
        events.publishEvent(ProcessSignal.property("READING_REQUEST", "create", propertyId, "READING_REQUEST", id));
        return created;
    }

    @Transactional(readOnly = true)
    List<WithProgress> ofProperty(long propertyId) {
        access.requireExists(propertyId);
        return requests.ofProperty(propertyId).stream().map(r -> new WithProgress(r, requests.progress(r))).toList();
    }

    @Transactional(readOnly = true)
    WithProgress get(long id) {
        ReadingRequestView request = requests.find(id).orElseThrow(PropertyAccess::notFound);
        return new WithProgress(request, requests.progress(request));
    }

    /** One reminder to the tenants of the units still missing, after the deadline (decision 183). */
    WithProgress remind(long id, int version) {
        WithProgress current = get(id);
        ReadingRequestView request = current.request();
        boolean due = LocalDate.now(clock).isAfter(request.deadline());
        if (!"OPEN".equals(request.status()) || request.remindedAt() != null || !due) {
            throw new ConflictException(ProblemCodes.READING_REMINDER_NOT_POSSIBLE,
                    "A reading request is reminded once, after its deadline, while it is open.");
        }
        if (!requests.setReminded(id, version, clock.instant())) {
            throw new ConcurrentModificationException();
        }
        WithProgress reminded = get(id);
        notify(reminded, true);
        return reminded;
    }

    WithProgress close(long id, int version) {
        WithProgress request = get(id);
        if (!requests.close(id, version)) {
            throw new ConcurrentModificationException();
        }
        events.publishEvent(ProcessSignal.property("READING_REQUEST", "close", request.request().propertyId(),
                "READING_REQUEST", id));
        return get(id);
    }

    /** All tenants with a lease in scope when opened; on a reminder only those of units still missing. */
    private void notify(WithProgress request, boolean reminder) {
        List<Long> leases = request.units().stream()
                .filter(u -> !reminder || u.progress() == Progress.MISSING)
                .map(UnitProgress::leaseId).filter(Objects::nonNull).distinct().toList();
        if (leases.isEmpty()) {
            return;
        }
        Set<Long> tenants = requests.tenants(leases, LocalDate.now(clock));
        if (!tenants.isEmpty()) {
            events.publishEvent(new ReadingRequestNotice(request.request().id(), tenants, reminder));
        }
    }
}
