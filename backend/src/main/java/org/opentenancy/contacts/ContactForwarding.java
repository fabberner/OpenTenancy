package org.opentenancy.contacts;

import java.time.LocalDate;

import org.opentenancy.shared.address.Address;
import org.springframework.stereotype.Component;

/** Lets other modules record the new address of a contact, e.g. from a move-out protocol (requirement 020). */
@Component
public class ContactForwarding {

    private final ContactAddressRepository addresses;

    ContactForwarding(ContactAddressRepository addresses) {
        this.addresses = addresses;
    }

    /** Adds a FORWARDING address valid from the day. */
    public void add(long contactId, Address address, LocalDate validFrom) {
        addresses.insert(contactId, AddressType.FORWARDING, address, validFrom, null);
    }
}
