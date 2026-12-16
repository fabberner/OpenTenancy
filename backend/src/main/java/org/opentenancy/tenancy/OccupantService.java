package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.opentenancy.communication.RequestLetters;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tenancy.LeaseOccupantRepository.Occupant;
import org.opentenancy.tenancy.LeaseOccupantRepository.Permission;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Co-residents and permissions of a lease (requirement 061, decisions 174-176): a person moving in or out changes the
 * number of persons from that day; taking in a person other than spouse, registered partner or child needs the
 * landlord's permission (§ 540 BGB), given by letter; sublease permissions and refusals are letters too.
 */
@Service
@Transactional
class OccupantService {

    /** Relationships that need the landlord's permission (decision 174). */
    static final Set<String> NEEDS_PERMISSION = Set.of("PARTNER", "RELATIVE", "OTHER");

    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final LeaseOccupantRepository occupants;
    private final RequestLetters letters;

    OccupantService(LeaseRepository leases, LeasePartsRepository parts, LeaseOccupantRepository occupants,
            RequestLetters letters) {
        this.leases = leases;
        this.parts = parts;
        this.occupants = occupants;
        this.letters = letters;
    }

    record Overview(List<Occupant> occupants, List<Permission> permissions) {
    }

    @Transactional(readOnly = true)
    Overview overview(long leaseId) {
        leases.find(leaseId).orElseThrow(OccupantService::notFound);
        return new Overview(occupants.occupants(leaseId), occupants.permissions(leaseId));
    }

    /** A person moves in: recorded, one person more from the day, a permission letter where needed. */
    long moveIn(long leaseId, String firstName, String lastName, String relationship, LocalDate date,
            Long requestId) {
        Lease lease = changeable(leaseId);
        requireWithinLease(lease, date, "date");
        long id = occupants.insertOccupant(leaseId, firstName, lastName, relationship, date, requestId);
        changeOccupancy(leaseId, date, 1);
        if (NEEDS_PERMISSION.contains(relationship)) {
            String name = firstName + " " + lastName;
            long document = letters.writeToTenants(leaseId, RequestLetters.CO_RESIDENT_PERMISSION,
                    new RequestLetters.Permission(name, date, null, null, null, null, null));
            occupants.insertPermission(leaseId, "CO_RESIDENT", name, null, date, null, null, null, "GRANTED", null,
                    document, requestId);
        }
        return id;
    }

    /** A person moves out on the day: one person less from the day after. */
    void moveOut(long leaseId, long occupantId, int version, LocalDate date) {
        Lease lease = changeable(leaseId);
        Occupant occupant = occupants.occupant(leaseId, occupantId).orElseThrow(OccupantService::notFound);
        if (occupant.movedOutOn() != null) {
            throw new ConflictException(ProblemCodes.OCCUPANT_MOVED_OUT, "The person has moved out already.");
        }
        if (date.isBefore(occupant.movedInOn())) {
            throw new FieldValidationException("date", "NotBeforeMoveIn");
        }
        requireWithinLease(lease, date, "date");
        if (!occupants.moveOut(occupantId, version, date)) {
            throw new ConcurrentModificationException();
        }
        LocalDate from = date.plusDays(1);
        if (lease.data().endDate() == null || !from.isAfter(lease.data().endDate())) {
            changeOccupancy(leaseId, from, -1);
        }
    }

    /**
     * A sublease permission or refusal with its letter (decision 176); a permission may carry a surcharge note,
     * printed after the conditions (§ 553 (2) BGB, decision 630).
     */
    long decideSublease(long leaseId, boolean granted, String persons, String scope, LocalDate from, LocalDate to,
            String conditions, String surchargeNote, String reason, Long requestId) {
        changeable(leaseId);
        long document = letters.writeToTenants(leaseId,
                granted ? RequestLetters.SUBLEASE_PERMISSION : RequestLetters.SUBLEASE_REFUSAL,
                new RequestLetters.Permission(persons, from, to, scope, conditions, surchargeNote, reason));
        return occupants.insertPermission(leaseId, "SUBLEASE", persons, scope, from, to, conditions, surchargeNote,
                granted ? "GRANTED" : "REFUSED", reason, document, requestId);
    }

    /** The occupants living in the dwelling on the day. */
    @Transactional(readOnly = true)
    List<Occupant> livingOn(long leaseId, LocalDate day) {
        return occupants.occupants(leaseId).stream().filter(o -> o.livesThereOn(day)).toList();
    }

    private void changeOccupancy(long leaseId, LocalDate date, int delta) {
        OccupancyChange.Result change = OccupancyChange.apply(parts.occupancy(leaseId), date, delta);
        for (OccupancyChange.Update update : change.updates()) {
            if (!parts.updateOccupancy(leaseId, update.periodId(), update.version(), update.validFrom(),
                    update.persons())) {
                throw new ConcurrentModificationException();
            }
        }
        if (change.insert() != null) {
            parts.insertOccupancy(leaseId, change.insert().validFrom(), change.insert().persons());
        }
    }

    private Lease changeable(long leaseId) {
        leases.lock(leaseId);
        Lease lease = leases.find(leaseId).orElseThrow(OccupantService::notFound);
        if (lease.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
        return lease;
    }

    private static void requireWithinLease(Lease lease, LocalDate date, String field) {
        if (date.isBefore(lease.data().startDate())
                || (lease.data().endDate() != null && date.isAfter(lease.data().endDate()))) {
            throw new FieldValidationException(field, "WithinLease");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
