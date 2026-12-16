package org.opentenancy.property;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Business rules for owners of properties and units (requirement 004). */
@Service
@Transactional
class OwnershipService {

    private static final Comparator<String> NAME_ORDER = Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER);

    private final OwnershipRepository ownerships;
    private final UnitRepository units;
    private final PropertyAccess access;
    private final Clock clock;

    OwnershipService(OwnershipRepository ownerships, UnitRepository units, PropertyAccess access, Clock clock) {
        this.ownerships = ownerships;
        this.units = units;
        this.access = access;
        this.clock = clock;
    }

    /** Ownerships of a property with the share totals, both as of the given day. */
    record PropertyOwnerships(List<Ownership> ownerships, List<ShareTotal> shareTotals) {
    }

    /** The current business date (Europe/Berlin). */
    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Current ownerships first, then future and former ones; each by scope (whole property first) and owner. */
    @Transactional(readOnly = true)
    PropertyOwnerships listByProperty(long propertyId, LocalDate today) {
        access.requireExists(propertyId);
        List<Ownership> sorted = ownerships.findByProperty(propertyId).stream()
                .sorted(byStatus(today)
                        .thenComparing(Ownership::unitName, NAME_ORDER)
                        .thenComparing(Ownership::ownerName, NAME_ORDER)
                        .thenComparing(Ownership::id))
                .toList();
        return new PropertyOwnerships(sorted, ShareTotal.of(sorted, today));
    }

    /** What a contact owns: current ownerships first, each by property and unit. */
    @Transactional(readOnly = true)
    List<Ownership> listByOwner(long contactId, LocalDate today) {
        if (!ownerships.contactExists(contactId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return ownerships.findByOwner(contactId).stream()
                .sorted(byStatus(today)
                        .thenComparing(Ownership::propertyName, NAME_ORDER)
                        .thenComparing(Ownership::unitName, NAME_ORDER)
                        .thenComparing(Ownership::id))
                .toList();
    }

    Ownership create(long propertyId, OwnershipData data) {
        access.requireChangeable(propertyId);
        ownerships.lockProperty(propertyId);
        validate(propertyId, data, null);
        long id = ownerships.insert(propertyId, data);
        return ownerships.find(propertyId, id).orElseThrow();
    }

    /** Also changes the owner or the scope. */
    Ownership update(long propertyId, long ownershipId, int version, OwnershipData data) {
        access.requireChangeable(propertyId);
        ownerships.lockProperty(propertyId);
        ownerships.find(propertyId, ownershipId).orElseThrow(PropertyAccess::notFound);
        validate(propertyId, data, ownershipId);
        if (!ownerships.update(propertyId, ownershipId, version, data)) {
            throw new ConcurrentModificationException();
        }
        return ownerships.find(propertyId, ownershipId).orElseThrow();
    }

    void delete(long propertyId, long ownershipId, int version) {
        access.requireChangeable(propertyId);
        ownerships.find(propertyId, ownershipId).orElseThrow(PropertyAccess::notFound);
        if (!ownerships.delete(propertyId, ownershipId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private void validate(long propertyId, OwnershipData data, Long ownershipId) {
        if (!ownerships.contactExists(data.ownerContactId())) {
            throw new FieldValidationException("ownerContactId", "ContactExists");
        }
        if (data.unitId() != null && units.find(propertyId, data.unitId()).isEmpty()) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
        if (ownerships.overlaps(propertyId, data, ownershipId)) {
            throw new FieldValidationException("validFrom", "NoOverlap");
        }
        if (data.letterRecipient() && data.unitId() == null) {
            throw new FieldValidationException("letterRecipient", "UnitOwnershipOnly");
        }
        if (data.letterRecipient() && ownerships.recipientOverlaps(propertyId, data, ownershipId)) {
            throw new FieldValidationException("letterRecipient", "OneRecipientPerUnit");
        }
    }

    private static Comparator<Ownership> byStatus(LocalDate today) {
        return Comparator.comparing(ownership -> OwnershipStatus.of(ownership.data(), today));
    }
}
