package org.opentenancy.property;

import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of a property's data (requirement 124), through {@link PropertyService#update}. */
@Component
class PropertyUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("name", "street", "house_number", "address_supplement",
            "zip_code", "city", "country_code", "description", "capping_limit_percent", "responsible_user_id");

    private final PropertyService service;

    PropertyUndo(PropertyService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "property";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        Property p = service.get(recordId).property();
        Address a = p.address();
        Address address = new Address(v.text("street", a.street()), v.text("house_number", a.houseNumber()),
                v.text("address_supplement", a.addressSupplement()), v.text("zip_code", a.zipCode()),
                v.text("city", a.city()), v.text("country_code", a.countryCode()));
        service.update(recordId, p.version(), v.text("name", p.name()), address,
                v.text("description", p.description()),
                v.integer("capping_limit_percent", p.cappingLimitPercent()),
                v.id("responsible_user_id", p.responsibleUserId()));
    }
}
