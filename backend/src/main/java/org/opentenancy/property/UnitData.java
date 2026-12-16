package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The changeable values of a unit, already normalized to its type (see {@link #forType()}). */
record UnitData(long buildingId, UnitType type, String name, String floor, BigDecimal areaSqm,
        BigDecimal numberOfRooms, Integer numberOfBathrooms, Integer numberOfBalconies, Integer numberOfFloors,
        boolean hasGarden, boolean hasKitchenRoom, boolean hasBuiltInKitchen, Integer yearOfLastRenovation,
        boolean subsidizedHousing, LocalDate subsidyBindingUntil, String description, BigDecimal heatedAreaSqm) {

    /** Drops the values that do not apply to the type (requirement 002). */
    UnitData forType() {
        boolean details = type.hasLivingDetails();
        boolean subsidy = type.canBeSubsidized() && subsidizedHousing;
        return new UnitData(buildingId, type, name, floor, areaSqm,
                details ? numberOfRooms : null,
                details ? numberOfBathrooms : null,
                details ? numberOfBalconies : null,
                details ? numberOfFloors : null,
                details && hasGarden,
                details && hasKitchenRoom,
                details && hasBuiltInKitchen,
                details ? yearOfLastRenovation : null,
                subsidy,
                subsidy ? subsidyBindingUntil : null,
                description,
                heatedAreaSqm);
    }
}
