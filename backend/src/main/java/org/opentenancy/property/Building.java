package org.opentenancy.property;

import java.math.BigDecimal;

import org.opentenancy.shared.address.Address;

/** A building of a property as stored; {@code address} is null if it is the property's address. */
record Building(long id, long propertyId, String name, Address address, Integer yearOfConstruction,
        boolean historicPreservation, BigDecimal residentialAreaSqm, BigDecimal commercialAreaSqm,
        Integer numberOfFloors, String description, int version) {
}
