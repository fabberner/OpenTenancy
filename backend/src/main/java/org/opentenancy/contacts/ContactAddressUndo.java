package org.opentenancy.contacts;

import org.opentenancy.contacts.ContactApi.AddressRequest;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of a contact's address (requirement 132), through {@link ContactService#updateAddress}. */
@Component
class ContactAddressUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("type", "street", "house_number", "address_supplement",
            "zip_code", "city", "country_code", "valid_from", "valid_to");

    private final ContactService service;
    private final ContactAddressRepository addresses;

    ContactAddressUndo(ContactService service, ContactAddressRepository addresses) {
        this.service = service;
        this.addresses = addresses;
    }

    @Override
    public String table() {
        return "contact_address";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        long contactId = addresses.contactOf(recordId).orElseThrow(ContactService::notFound);
        ContactAddress current = addresses.find(contactId, recordId).orElseThrow(ContactService::notFound);
        Address a = current.address();
        Address address = new Address(v.text("street", a.street()), v.text("house_number", a.houseNumber()),
                v.text("address_supplement", a.addressSupplement()), v.text("zip_code", a.zipCode()),
                v.text("city", a.city()), v.text("country_code", a.countryCode()));
        service.updateAddress(contactId, recordId, current.version(),
                new AddressRequest(v.enumValue("type", AddressType.class, current.type()), address,
                        v.date("valid_from", current.validFrom()), v.date("valid_to", current.validTo()),
                        current.version()));
    }
}
