package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.CONTACT;

import java.util.Optional;

import org.opentenancy.contacts.ContactApi.AddressRequest;
import org.opentenancy.contacts.ContactApi.ContactRequest;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.importing.Validated;
import jakarta.validation.Validator;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

/**
 * Contacts from the property workbook (requirement 156): an owner or tenant is reused when a contact with the same
 * email, or the same name, exists; otherwise created with the validation of the contact form.
 */
@Component
public class ContactWorkbook {

    /** A person or company of a sheet; the postal address is optional. */
    public record Person(String salutation, String firstName, String lastName, String companyName, String email,
            String phone, String street, String houseNumber, String zipCode, String city) {

        @Override
        public String toString() {
            return "Person[redacted]";
        }
    }

    /** The contact, whether it was created now, and its display name (requirement 222, L50). */
    public record Found(long id, boolean created, String displayName) {

        @Override
        public String toString() {
            return "Found[id=" + id + ", created=" + created + "]";
        }
    }

    private final ContactService contacts;
    private final DSLContext dsl;
    private final Validator validator;

    ContactWorkbook(ContactService contacts, DSLContext dsl, Validator validator) {
        this.contacts = contacts;
        this.dsl = dsl;
        this.validator = validator;
    }

    public Found findOrCreate(Person person) {
        Optional<Found> existing = existing(person);
        if (existing.isPresent()) {
            return existing.get();
        }
        boolean company = blank(person.firstName()) && blank(person.lastName()) && !blank(person.companyName());
        ContactRequest request = Validated.check(validator, new ContactRequest(
                company ? ContactKind.COMPANY : ContactKind.PERSON, salutation(person.salutation()), null,
                person.firstName(), person.lastName(), person.companyName(), person.email(), null, person.phone(),
                null, null, false, null, null, null, null, null));
        var contact = contacts.create(request.toData()).contact();
        long id = contact.id();
        if (!blank(person.street())) {
            AddressRequest address = Validated.check(validator, new AddressRequest(AddressType.CURRENT,
                    new Address(person.street(), person.houseNumber(), null, person.zipCode(), person.city(), "DE"),
                    null, null, null));
            contacts.createAddress(id, address);
        }
        return new Found(id, true, contact.displayName());
    }

    /**
     * A contact named in a lease row: by email, or by "last name, first name", or by company name.
     */
    public Optional<Found> find(String nameOrEmail) {
        String value = nameOrEmail == null ? "" : nameOrEmail.strip();
        if (value.isEmpty()) {
            return Optional.empty();
        }
        if (value.contains("@")) {
            return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT)
                    .where(DSL.lower(CONTACT.EMAIL).eq(value.toLowerCase())).orderBy(CONTACT.ID).limit(1)
                    .fetchOptional(r -> new Found(r.value1(), false, r.value2()));
        }
        String[] parts = value.split(",", 2);
        var byName = parts.length == 2
                ? CONTACT.LAST_NAME.equalIgnoreCase(parts[0].strip()).and(CONTACT.FIRST_NAME.equalIgnoreCase(
                        parts[1].strip()))
                : CONTACT.COMPANY_NAME.equalIgnoreCase(value).or(CONTACT.DISPLAY_NAME.equalIgnoreCase(value));
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT).where(byName).orderBy(CONTACT.ID).limit(1)
                .fetchOptional(r -> new Found(r.value1(), false, r.value2()));
    }

    private Optional<Found> existing(Person person) {
        if (!blank(person.email())) {
            Optional<Found> byEmail = find(person.email());
            if (byEmail.isPresent()) {
                return byEmail;
            }
        }
        if (!blank(person.lastName())) {
            return find(person.lastName() + ", " + (person.firstName() == null ? "" : person.firstName()));
        }
        return blank(person.companyName()) ? Optional.empty() : find(person.companyName());
    }

    private static Salutation salutation(String value) {
        String v = value == null ? "" : value.strip().toLowerCase();
        return switch (v) {
            case "herr", "mr", "mr." -> Salutation.MR;
            case "frau", "ms", "mrs", "ms.", "mrs." -> Salutation.MS;
            case "divers", "diverse" -> Salutation.DIVERSE;
            default -> Salutation.NONE;
        };
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
