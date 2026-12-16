package org.opentenancy.property;

import java.math.BigDecimal;

import org.opentenancy.shared.address.Address;

/** The changeable values of a building, validated by the API layer. */
record BuildingData(String name, Address address, Integer yearOfConstruction, boolean historicPreservation,
        BigDecimal residentialAreaSqm, BigDecimal commercialAreaSqm, Integer numberOfFloors, String description) {

    /** The building that is created together with a property (domain model, decision 12). */
    static BuildingData firstBuildingOf(String propertyName) {
        return new BuildingData(propertyName, null, null, false, null, null, null, null);
    }
}
