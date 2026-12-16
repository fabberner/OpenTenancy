package org.opentenancy.property;

import java.util.List;
import java.util.function.Supplier;

import org.opentenancy.documents.DocumentReferences;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business rules for units (requirement 002). */
@Service
@Transactional
class UnitService {

    private static final String UNIT_NAME_UNIQUE = "unit_name_unique";

    private final UnitRepository units;
    private final BuildingRepository buildings;
    private final OwnershipRepository ownerships;
    private final PropertyAccess access;
    private final DocumentReferences documents;
    private final MeterRepository meters;
    private final ApplicationEventPublisher events;

    UnitService(UnitRepository units, BuildingRepository buildings, OwnershipRepository ownerships,
            PropertyAccess access, DocumentReferences documents,
            MeterRepository meters, ApplicationEventPublisher events) {
        this.meters = meters;
        this.events = events;
        this.units = units;
        this.buildings = buildings;
        this.ownerships = ownerships;
        this.access = access;
        this.documents = documents;
    }

    @Transactional(readOnly = true)
    List<Unit> list(long propertyId) {
        access.requireExists(propertyId);
        return units.findByProperty(propertyId);
    }

    /** A unit by its own ID, with the property it belongs to (unit page, requirement 058). */
    @Transactional(readOnly = true)
    UnitRepository.UnitWithProperty get(long unitId) {
        return units.findWithProperty(unitId).orElseThrow(PropertyAccess::notFound);
    }

    Unit create(long propertyId, UnitData data) {
        access.requireChangeable(propertyId);
        requireBuildingOf(propertyId, data.buildingId());
        long id = withUniqueName(() -> units.insert(data));
        return units.find(propertyId, id).orElseThrow();
    }

    /** Also moves the unit to another building of the same property. */
    Unit update(long propertyId, long unitId, int version, UnitData data) {
        access.requireChangeable(propertyId);
        units.find(propertyId, unitId).orElseThrow(PropertyAccess::notFound);
        requireBuildingOf(propertyId, data.buildingId());
        boolean updated = withUniqueName(() -> units.update(unitId, version, data));
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        return units.find(propertyId, unitId).orElseThrow();
    }

    /**
     * Units with owners (requirement 004) or documents (requirement 005) cannot be deleted; units in leases
     * (requirement 006) are protected by their foreign key, so this module does not need to know about leases.
     */
    void delete(long propertyId, long unitId, int version) {
        access.requireChangeable(propertyId);
        units.find(propertyId, unitId).orElseThrow(PropertyAccess::notFound);
        if (ownerships.countByUnit(unitId) > 0) {
            throw new ConflictException(ProblemCodes.UNIT_HAS_OWNERS,
                    "A unit with owners cannot be deleted. Delete its ownerships first.");
        }
        if (meters.existForUnit(unitId)) {
            throw new ConflictException(ProblemCodes.HAS_METERS, "A unit with meters cannot be deleted.");
        }
        if (documents.existForUnit(unitId)) {
            throw new ConflictException(ProblemCodes.HAS_DOCUMENTS,
                    "A unit with documents cannot be deleted. Delete its documents first.");
        }
        // Requirement 216: its upcoming appointments are cancelled and the invited contacts told.
        events.publishEvent(new ObjectDeleting(ObjectDeleting.UNIT, unitId));
        boolean deleted;
        try {
            deleted = units.delete(unitId, version);
        } catch (DataIntegrityViolationException _) {
            throw new ConflictException(ProblemCodes.UNIT_HAS_LEASES,
                    "A unit with leases cannot be deleted.");
        }
        if (!deleted) {
            throw new ConcurrentModificationException();
        }
    }

    private void requireBuildingOf(long propertyId, long buildingId) {
        if (buildings.find(propertyId, buildingId).isEmpty()) {
            throw new FieldValidationException("buildingId", "BuildingOfProperty");
        }
    }

    private static <T> T withUniqueName(Supplier<T> change) {
        try {
            return change.get();
        } catch (DuplicateKeyException e) {
            if (e.getMessage() != null && e.getMessage().contains(UNIT_NAME_UNIQUE)) {
                throw new FieldValidationException("name", "Unique");
            }
            throw e;
        }
    }
}
