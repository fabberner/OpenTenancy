package org.opentenancy.property;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Checks shared by everything that belongs to a property: it exists and is not archived. */
@Component
class PropertyAccess {

    private final PropertyRepository properties;

    PropertyAccess(PropertyRepository properties) {
        this.properties = properties;
    }

    Property requireExists(long propertyId) {
        return properties.find(propertyId).orElseThrow(PropertyAccess::notFound);
    }

    /** Archived properties, their buildings and units are read-only until restored. */
    Property requireChangeable(long propertyId) {
        Property property = requireExists(propertyId);
        if (property.archived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
        return property;
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
