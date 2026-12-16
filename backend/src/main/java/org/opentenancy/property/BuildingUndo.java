package org.opentenancy.property;

import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of a building's data (requirement 132), through {@link PropertyService#updateBuilding}. */
@Component
class BuildingUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("name", "street", "house_number", "address_supplement",
            "zip_code", "city", "country_code", "year_of_construction", "historic_preservation",
            "residential_area_sqm", "commercial_area_sqm", "number_of_floors", "description");

    private final PropertyService service;
    private final BuildingRepository buildings;

    BuildingUndo(PropertyService service, BuildingRepository buildings) {
        this.service = service;
        this.buildings = buildings;
    }

    @Override
    public String table() {
        return "building";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        Building b = buildings.find(recordId).orElseThrow(PropertyAccess::notFound);
        Address a = b.address() == null ? new Address(null, null, null, null, null, null) : b.address();
        String street = v.text("street", a.street());
        // A building without its own street uses the address of the property (the form leaves it empty).
        Address address = street == null ? null : new Address(street, v.text("house_number", a.houseNumber()),
                v.text("address_supplement", a.addressSupplement()), v.text("zip_code", a.zipCode()),
                v.text("city", a.city()), v.text("country_code", a.countryCode()));
        BuildingData data = new BuildingData(v.text("name", b.name()), address,
                v.integer("year_of_construction", b.yearOfConstruction()),
                v.bool("historic_preservation", b.historicPreservation()),
                v.decimal("residential_area_sqm", b.residentialAreaSqm()),
                v.decimal("commercial_area_sqm", b.commercialAreaSqm()),
                v.integer("number_of_floors", b.numberOfFloors()), v.text("description", b.description()));
        service.updateBuilding(b.propertyId(), recordId, b.version(), data);
    }
}
