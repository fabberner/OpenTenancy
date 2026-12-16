package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.ContactAddressRecord;
import org.opentenancy.shared.address.Address;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class ContactAddressRepository {

    private final DSLContext dsl;

    ContactAddressRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Current address first, then forwarding, then previous ones (newest first). */
    List<ContactAddress> findByContact(long contactId) {
        Field<Integer> typeOrder = DSL.case_(CONTACT_ADDRESS.TYPE)
                .when(AddressType.CURRENT.name(), 0)
                .when(AddressType.FORWARDING.name(), 1)
                .else_(2);
        return dsl.selectFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId))
                .orderBy(typeOrder, CONTACT_ADDRESS.VALID_TO.desc().nullsFirst(), CONTACT_ADDRESS.ID.desc())
                .fetch(ContactAddressRepository::toAddress);
    }

    /** The contact of a contact address (undo from the history, requirement 132); empty if it is gone. */
    Optional<Long> contactOf(long addressId) {
        return dsl.select(CONTACT_ADDRESS.CONTACT_ID).from(CONTACT_ADDRESS).where(CONTACT_ADDRESS.ID.eq(addressId))
                .fetchOptional(CONTACT_ADDRESS.CONTACT_ID);
    }

    Optional<ContactAddress> find(long contactId, long addressId) {
        return dsl.selectFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId), CONTACT_ADDRESS.ID.eq(addressId))
                .fetchOptional(ContactAddressRepository::toAddress);
    }

    long insert(long contactId, AddressType type, Address address, LocalDate validFrom, LocalDate validTo) {
        Map<Field<?>, Object> values = values(type, address, validFrom, validTo);
        values.put(CONTACT_ADDRESS.CONTACT_ID, contactId);
        return dsl.insertInto(CONTACT_ADDRESS).set(values).returning(CONTACT_ADDRESS.ID)
                .fetchSingle(CONTACT_ADDRESS.ID);
    }

    boolean update(long contactId, long addressId, int expectedVersion, AddressType type, Address address,
            LocalDate validFrom, LocalDate validTo) {
        return dsl.update(CONTACT_ADDRESS).set(values(type, address, validFrom, validTo))
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId), CONTACT_ADDRESS.ID.eq(addressId),
                        CONTACT_ADDRESS.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long contactId, long addressId, int expectedVersion) {
        return dsl.deleteFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId), CONTACT_ADDRESS.ID.eq(addressId),
                        CONTACT_ADDRESS.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    private static Map<Field<?>, Object> values(AddressType type, Address address, LocalDate validFrom,
            LocalDate validTo) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(CONTACT_ADDRESS.TYPE, type.name());
        values.put(CONTACT_ADDRESS.STREET, address.street());
        values.put(CONTACT_ADDRESS.HOUSE_NUMBER, address.houseNumber());
        values.put(CONTACT_ADDRESS.ADDRESS_SUPPLEMENT, address.addressSupplement());
        values.put(CONTACT_ADDRESS.ZIP_CODE, address.zipCode());
        values.put(CONTACT_ADDRESS.CITY, address.city());
        values.put(CONTACT_ADDRESS.COUNTRY_CODE, address.countryCode());
        values.put(CONTACT_ADDRESS.VALID_FROM, validFrom);
        values.put(CONTACT_ADDRESS.VALID_TO, validTo);
        return values;
    }

    private static ContactAddress toAddress(ContactAddressRecord r) {
        return new ContactAddress(r.getId(), AddressType.valueOf(r.getType()),
                new Address(r.getStreet(), r.getHouseNumber(), r.getAddressSupplement(), r.getZipCode(), r.getCity(),
                        r.getCountryCode()),
                r.getValidFrom(), r.getValidTo(), r.getVersion());
    }
}
