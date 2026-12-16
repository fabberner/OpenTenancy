package org.opentenancy.contacts;

import java.time.LocalDate;

import org.opentenancy.shared.address.Address;

/** An address of a contact as stored. */
record ContactAddress(long id, AddressType type, Address address, LocalDate validFrom, LocalDate validTo,
        int version) {
}
