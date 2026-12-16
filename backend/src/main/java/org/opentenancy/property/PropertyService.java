package org.opentenancy.property;

import java.util.List;
import java.util.function.Supplier;

import org.opentenancy.documents.DocumentReferences;
import org.opentenancy.documents.PictureGallery;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Business rules for properties and buildings (requirement 001). */
@Service
@Transactional
class PropertyService {

    private static final String BUILDING_NAME_UNIQUE = "building_name_unique";

    private final PropertyRepository properties;
    private final BuildingRepository buildings;
    private final UnitRepository units;
    private final PropertyAccess access;
    private final DocumentReferences documents;
    private final MeterRepository meters;
    private final PictureGallery pictures;
    private final ApplicationEventPublisher events;

    @SuppressWarnings("java:S107") // Deleting a property tells the appointments (requirement 216).
    PropertyService(PropertyRepository properties, BuildingRepository buildings, UnitRepository units,
            PropertyAccess access, DocumentReferences documents, MeterRepository meters, PictureGallery pictures,
            ApplicationEventPublisher events) {
        this.meters = meters;
        this.events = events;
        this.pictures = pictures;
        this.properties = properties;
        this.buildings = buildings;
        this.units = units;
        this.access = access;
        this.documents = documents;
    }

    @Transactional(readOnly = true)
    PageResponse<PropertySummary> list(PageQuery query, boolean includeArchived, Long responsibleUserId) {
        return properties.list(query, includeArchived, responsibleUserId);
    }

    PageResponse<PropertySummary> list(PageQuery query, boolean includeArchived, Long responsibleUserId,
            PropertyKind kind, boolean withPinnedNote) {
        return properties.list(query, includeArchived, responsibleUserId, kind, withPinnedNote);
    }

    /**
     * Sets the cover picture of the property or – with {@code unitId} – of one of its units, or removes it without
     * {@code documentId} (requirement 049). The picture must be an own picture of the property.
     */
    void setCover(long propertyId, Long unitId, Long documentId) {
        requireChangeable(propertyId);
        if (documentId != null && !pictures.isPictureOf(documentId, propertyId)) {
            throw new FieldValidationException("documentId", "PictureOfProperty");
        }
        boolean changed = unitId == null ? properties.setCover(propertyId, documentId)
                : units.setCover(propertyId, unitId, documentId);
        if (!changed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @Transactional(readOnly = true)
    PropertyDetails get(long id) {
        return new PropertyDetails(access.requireExists(id), buildings.findByProperty(id));
    }

    /** Creates the property and its first building with the same name and address (decision 12). */
    PropertyDetails create(String name, Address address, String description, int cappingLimitPercent,
            Long responsibleUserId) {
        requireActiveUser(responsibleUserId);
        long id = properties.insert(name, address, description, cappingLimitPercent, responsibleUserId);
        buildings.insert(id, BuildingData.firstBuildingOf(name));
        return get(id);
    }

    PropertyDetails update(long id, int version, String name, Address address, String description,
            int cappingLimitPercent, Long responsibleUserId) {
        requireChangeable(id);
        requireActiveUser(responsibleUserId);
        boolean otherCountry = buildings.findByProperty(id).stream()
                .anyMatch(b -> b.address() != null && !b.address().countryCode().equals(address.countryCode()));
        if (otherCountry) {
            // The country decides the jurisdiction (decision 195): buildings with an own address follow it first.
            throw new FieldValidationException("address.countryCode", "BuildingsInOtherCountry");
        }
        if (!properties.update(id, version, name, address, description, cappingLimitPercent, responsibleUserId)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** A building lies in the country of its property, which decides the jurisdiction (decision 195). */
    private void requireSameCountry(long propertyId, BuildingData data) {
        if (data.address() == null) {
            return;
        }
        String country = properties.find(propertyId).map(p -> p.address().countryCode()).orElse(null);
        if (country != null && !country.equals(data.address().countryCode())) {
            throw new FieldValidationException("address.countryCode", "SameCountryAsProperty");
        }
    }

    /** The responsible user (requirement 022) must be an active user of the organization. */
    private void requireActiveUser(Long userId) {
        if (userId != null && !properties.isActiveUser(userId)) {
            throw new FieldValidationException("responsibleUserId", "ActiveUser");
        }
    }

    PropertyDetails archive(long id, int version) {
        requireExists(id);
        if (!properties.setArchived(id, version, true)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    PropertyDetails restore(long id, int version) {
        requireExists(id);
        if (!properties.setArchived(id, version, false)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** Deletes the property with its buildings; with units it can only be archived (requirement 002). */
    void delete(long id, int version) {
        requireExists(id);
        if (units.countByProperty(id) > 0) {
            throw new ConflictException(ProblemCodes.PROPERTY_HAS_UNITS,
                    "A property with units cannot be deleted. Archive it instead.");
        }
        if (meters.existForProperty(id)) {
            throw new ConflictException(ProblemCodes.HAS_METERS, "A property with meters cannot be deleted.");
        }
        if (documents.existForProperty(id)) {
            throw new ConflictException(ProblemCodes.HAS_DOCUMENTS,
                    "A property with documents cannot be deleted. Delete its documents first.");
        }
        // Requirement 216: its upcoming appointments are cancelled and the invited contacts told.
        events.publishEvent(new ObjectDeleting(ObjectDeleting.PROPERTY, id));
        if (!properties.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    Building createBuilding(long propertyId, BuildingData data) {
        requireChangeable(propertyId);
        requireSameCountry(propertyId, data);
        long buildingId = withUniqueName(() -> buildings.insert(propertyId, data));
        return buildings.find(propertyId, buildingId).orElseThrow();
    }

    Building updateBuilding(long propertyId, long buildingId, int version, BuildingData data) {
        requireChangeable(propertyId);
        buildings.find(propertyId, buildingId).orElseThrow(PropertyAccess::notFound);
        requireSameCountry(propertyId, data);
        boolean updated = withUniqueName(() -> buildings.update(propertyId, buildingId, version, data));
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        return buildings.find(propertyId, buildingId).orElseThrow();
    }

    void deleteBuilding(long propertyId, long buildingId, int version) {
        requireChangeable(propertyId);
        buildings.find(propertyId, buildingId).orElseThrow(PropertyAccess::notFound);
        if (units.countByBuilding(buildingId) > 0) {
            throw new ConflictException(ProblemCodes.BUILDING_HAS_UNITS,
                    "A building with units cannot be deleted.");
        }
        if (meters.existForBuilding(buildingId)) {
            throw new ConflictException(ProblemCodes.HAS_METERS, "A building with meters cannot be deleted.");
        }
        if (buildings.countByProperty(propertyId) <= 1) {
            throw new ConflictException(ProblemCodes.LAST_BUILDING, "The last building of a property cannot be deleted.");
        }
        if (!buildings.delete(propertyId, buildingId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** A property with its buildings. */
    record PropertyDetails(Property property, List<Building> buildings) {
    }

    private void requireExists(long id) {
        access.requireExists(id);
    }

    private void requireChangeable(long id) {
        access.requireChangeable(id);
    }

    private static <T> T withUniqueName(Supplier<T> change) {
        try {
            return change.get();
        } catch (DuplicateKeyException e) {
            if (e.getMessage() != null && e.getMessage().contains(BUILDING_NAME_UNIQUE)) {
                throw new FieldValidationException("name", "Unique");
            }
            throw e;
        }
    }

}
