package org.opentenancy.property;

import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of a unit's data (requirement 124), through {@link UnitService#update}. */
@Component
class UnitUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("building_id", "type", "name", "floor", "area_sqm",
            "number_of_rooms", "number_of_bathrooms", "number_of_balconies", "number_of_floors", "has_garden",
            "has_kitchen_room", "has_built_in_kitchen", "year_of_last_renovation", "subsidized_housing",
            "subsidy_binding_until", "description", "heated_area_sqm");

    private final UnitService service;

    UnitUndo(UnitService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "unit";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        UnitRepository.UnitWithProperty current = service.get(recordId);
        Unit unit = current.unit();
        UnitData d = unit.data();
        UnitData data = new UnitData(v.id("building_id", d.buildingId()), v.enumValue("type", UnitType.class, d.type()),
                v.text("name", d.name()), v.text("floor", d.floor()), v.decimal("area_sqm", d.areaSqm()),
                v.decimal("number_of_rooms", d.numberOfRooms()), v.integer("number_of_bathrooms", d.numberOfBathrooms()),
                v.integer("number_of_balconies", d.numberOfBalconies()),
                v.integer("number_of_floors", d.numberOfFloors()), v.bool("has_garden", d.hasGarden()),
                v.bool("has_kitchen_room", d.hasKitchenRoom()), v.bool("has_built_in_kitchen", d.hasBuiltInKitchen()),
                v.integer("year_of_last_renovation", d.yearOfLastRenovation()),
                v.bool("subsidized_housing", d.subsidizedHousing()),
                v.date("subsidy_binding_until", d.subsidyBindingUntil()), v.text("description", d.description()),
                v.decimal("heated_area_sqm", d.heatedAreaSqm()));
        service.update(current.propertyId(), recordId, unit.version(), data.forType());
    }
}
