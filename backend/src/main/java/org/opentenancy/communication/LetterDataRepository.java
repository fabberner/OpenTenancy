package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_INCREASE;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.opentenancy.communication.LetterFacts.Address;
import org.opentenancy.communication.LetterFacts.Person;
import org.opentenancy.jooq.tables.Building;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Reads what letters show from the tables of the other modules: tenants and their address, contacts, tickets and
 * rent increases. Requires the tenant to be bound (row-level security). Everything here is personal data.
 */
@Repository
class LetterDataRepository {

    private static final Building UNIT_BUILDING = BUILDING.as("unit_building");

    private final DSLContext dsl;

    LetterDataRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Who receives the letter: address block, salutation and email addresses. */
    record Recipient(List<String> addressLines, String salutation, List<String> emails, List<String> withoutEmail) {

        @Override
        public String toString() {
            return "Recipient[emails=" + emails.size() + ", redacted]";
        }
    }

    /** Values of the placeholders and the objects the letter belongs to. */
    record LetterData(Recipient recipient, Map<String, String> values, Long leaseId, Long contactId, long propertyId,
            boolean propertyArchived) {

        @Override
        public String toString() {
            return "LetterData[leaseId=" + leaseId + ", contactId=" + contactId + ", redacted]";
        }
    }

    /** The sender as shown on letters and in emails: the sender name, else the organization name. */
    record Sender(String name, String replyTo) {
    }

    Sender sender() {
        return dsl.select(ORGANIZATION.NAME, ORGANIZATION.SENDER_NAME, ORGANIZATION.REPLY_TO_EMAIL).from(ORGANIZATION)
                .fetchOptional(r -> new Sender(r.value2() != null ? r.value2() : r.value1(), r.value3()))
                .orElseThrow();
    }

    /** The current tenants of the lease at the address of their unit. */
    Optional<LetterData> forLease(long leaseId, LocalDate today) {
        Record lease = dsl.select(LEASE.fields()).select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT, PROPERTY.STREET,
                        PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId)).fetchOne();
        if (lease == null) {
            return Optional.empty();
        }
        LocalDate start = lease.get(LEASE.START_DATE);
        LocalDate end = lease.get(LEASE.END_DATE);
        boolean covers = !start.isAfter(today) && (end == null || !end.isBefore(today));
        LocalDate day = covers ? today : start;
        List<Person> tenants = tenants(leaseId, day);

        List<? extends Record> units = units(leaseId);
        Address address = leaseAddress(lease, units);

        Map<String, String> values = new HashMap<>();
        values.put("lease.reference", lease.get(LEASE.REFERENCE));
        values.put("lease.startDate", LetterFacts.date(start));
        values.put("lease.endDate", LetterFacts.date(end));
        values.put("lease.moveInDate", LetterFacts.date(lease.get(LEASE.MOVE_IN_DATE) != null
                ? lease.get(LEASE.MOVE_IN_DATE) : start));
        values.put("lease.baseRent", LetterFacts.money(baseRent(leaseId, today)));
        values.put("tenant.names", tenants.stream().map(LetterFacts::plainName).collect(Collectors.joining(", ")));
        values.put("property.name", lease.get(PROPERTY.NAME));
        values.put("property.address", address.singleLine());
        values.put("unit.names", units.stream().map(u -> u.get(UNIT.NAME)).collect(Collectors.joining(", ")));
        Recipient recipient = recipient(tenants, address);
        return Optional.of(new LetterData(recipient, values, leaseId, null, lease.get(LEASE.PROPERTY_ID),
                lease.get(PROPERTY.ARCHIVED_AT) != null));
    }

    /** A contact at its current postal address; {@code propertyId} is 0 (not tied to a property). */
    Optional<LetterData> forContact(long contactId, LocalDate today) {
        return forContact(contactId, today, null);
    }

    /**
     * A contact at its current postal address, else at {@code fallback} (the unit address of the access code letter,
     * requirement 217, decision 617); {@code propertyId} is 0.
     */
    Optional<LetterData> forContact(long contactId, LocalDate today, Address fallback) {
        Optional<Person> person = dsl.selectFrom(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(LetterDataRepository::person);
        if (person.isEmpty()) {
            return Optional.empty();
        }
        Address address = currentAddress(contactId, today).orElse(fallback);
        Map<String, String> values = new HashMap<>();
        Recipient recipient = recipient(List.of(person.get()), address);
        values.put("contact.name", LetterFacts.plainName(person.get()));
        values.put("contact.salutation", recipient.salutation());
        values.put("contact.address", address == null ? null : String.join("\n", address.lines()));
        return Optional.of(new LetterData(recipient, values, null, contactId, 0, false));
    }

    /** The contact's current postal address: type {@code CURRENT}, valid today. */
    Optional<Address> currentAddress(long contactId, LocalDate today) {
        return dsl.selectFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId), CONTACT_ADDRESS.TYPE.eq("CURRENT"),
                        CONTACT_ADDRESS.VALID_FROM.isNull().or(CONTACT_ADDRESS.VALID_FROM.le(today)),
                        CONTACT_ADDRESS.VALID_TO.isNull().or(CONTACT_ADDRESS.VALID_TO.ge(today)))
                .orderBy(CONTACT_ADDRESS.VALID_FROM.desc().nullsLast(), CONTACT_ADDRESS.ID.desc())
                .limit(1)
                .fetchOptional(a -> new Address(a.getStreet(), a.getHouseNumber(), a.getAddressSupplement(),
                        a.getZipCode(), a.getCity()));
    }

    /**
     * For a tenant of exactly one lease running today (as current party of it), the address of that lease's unit as
     * letters to the lease use it (decision 617); empty for none or several.
     */
    Optional<Address> addressOfOnlyCurrentLease(long contactId, LocalDate today) {
        List<Long> leases = dsl.selectDistinct(LEASE.ID).from(LEASE_PARTY)
                .join(LEASE).on(LEASE.ID.eq(LEASE_PARTY.LEASE_ID))
                .where(LEASE_PARTY.CONTACT_ID.eq(contactId), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(today)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(today)),
                        LEASE.START_DATE.le(today), LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)))
                .fetch(Record1::value1);
        return leases.size() == 1 ? Optional.of(leaseAddress(leases.getFirst())) : Optional.empty();
    }

    /** The address of the first unit of the lease with a street, else of the property. */
    private Address leaseAddress(long leaseId) {
        Record property = dsl.select(PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId)).fetchOne();
        return leaseAddress(property, units(leaseId));
    }

    private List<? extends Record> units(long leaseId) {
        return dsl.select(UNIT.NAME, BUILDING.STREET, BUILDING.HOUSE_NUMBER, BUILDING.ZIP_CODE, BUILDING.CITY)
                .from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)).orderBy(UNIT.NAME).fetch();
    }

    private static Address leaseAddress(Record property, List<? extends Record> units) {
        Record withAddress = units.stream().filter(u -> u.get(BUILDING.STREET) != null).findFirst().orElse(null);
        return withAddress != null
                ? new Address(withAddress.get(BUILDING.STREET), withAddress.get(BUILDING.HOUSE_NUMBER), null,
                        withAddress.get(BUILDING.ZIP_CODE), withAddress.get(BUILDING.CITY))
                : new Address(property.get(PROPERTY.STREET), property.get(PROPERTY.HOUSE_NUMBER), null,
                        property.get(PROPERTY.ZIP_CODE), property.get(PROPERTY.CITY));
    }

    /** The contractor of the ticket with the ticket's data; empty without ticket or contractor. */
    Optional<LetterData> forTicket(long ticketId, LocalDate today) {
        Record ticket = dsl.select(TICKET.fields()).select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT, PROPERTY.STREET,
                        PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY, UNIT.NAME, BUILDING.NAME,
                        UNIT_BUILDING.NAME, COMPONENT.NAME)
                .from(TICKET).join(PROPERTY).on(PROPERTY.ID.eq(TICKET.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(TICKET.UNIT_ID))
                .leftJoin(UNIT_BUILDING).on(UNIT_BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(BUILDING).on(BUILDING.ID.eq(TICKET.BUILDING_ID))
                .leftJoin(COMPONENT).on(COMPONENT.ID.eq(TICKET.COMPONENT_ID))
                .where(TICKET.ID.eq(ticketId)).fetchOne();
        if (ticket == null || ticket.get(TICKET.VENDOR_CONTACT_ID) == null) {
            return Optional.empty();
        }
        LetterData contact = forContact(ticket.get(TICKET.VENDOR_CONTACT_ID), today).orElseThrow();
        Map<String, String> values = new HashMap<>(contact.values());
        values.put("ticket.reference", "T-%06d".formatted(ticket.get(TICKET.NUMBER)));
        values.put("ticket.title", ticket.get(TICKET.TITLE));
        values.put("ticket.description", ticket.get(TICKET.DESCRIPTION));
        String building = ticket.get(BUILDING.NAME) != null ? ticket.get(BUILDING.NAME) : ticket.get(UNIT_BUILDING.NAME);
        values.put("ticket.place", Stream.of(building, ticket.get(UNIT.NAME), ticket.get(COMPONENT.NAME))
                .filter(s -> s != null).collect(Collectors.joining(", ")));
        values.put("ticket.costLimit", LetterFacts.money(ticket.get(TICKET.COST_LIMIT)));
        values.put("ticket.reportedAt", LetterFacts.date(ticket.get(TICKET.REPORTED_AT)));
        values.put("property.name", ticket.get(PROPERTY.NAME));
        values.put("property.address", new Address(ticket.get(PROPERTY.STREET), ticket.get(PROPERTY.HOUSE_NUMBER),
                null, ticket.get(PROPERTY.ZIP_CODE), ticket.get(PROPERTY.CITY)).singleLine());
        return Optional.of(new LetterData(contact.recipient(), values, null, contact.contactId(),
                ticket.get(TICKET.PROPERTY_ID), ticket.get(PROPERTY.ARCHIVED_AT) != null));
    }

    /** Kind and status of a rent increase and its lease, for bulk letters (requirement 026). */
    record IncreaseInfo(long id, long leaseId, String kind, String status, String label) {
    }

    /** The increases with a short label (lease reference and property, no tenant names). */
    Map<Long, IncreaseInfo> increases(List<Long> ids) {
        return dsl.select(RENT_INCREASE.ID, RENT_INCREASE.LEASE_ID, RENT_INCREASE.KIND, RENT_INCREASE.STATUS,
                        LEASE.REFERENCE, PROPERTY.NAME)
                .from(RENT_INCREASE)
                .join(LEASE).on(LEASE.ID.eq(RENT_INCREASE.LEASE_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(RENT_INCREASE.ID.in(ids))
                .fetchMap(RENT_INCREASE.ID, r -> new IncreaseInfo(r.value1(), r.value2(), r.value3(), r.value4(),
                        (r.value5() == null ? "#" + r.value2() : r.value5()) + " · " + r.value6()));
    }

    /** The tenants of the increase's lease with old and new rent, index values and dates (decision 33). */
    Optional<LetterData> forIncrease(long increaseId, LocalDate today) {
        Record increase = dsl.selectFrom(RENT_INCREASE).where(RENT_INCREASE.ID.eq(increaseId)).fetchOne();
        if (increase == null) {
            return Optional.empty();
        }
        LetterData lease = forLease(increase.get(RENT_INCREASE.LEASE_ID), today).orElseThrow();
        BigDecimal current = increase.get(RENT_INCREASE.CURRENT_BASE_RENT);
        BigDecimal next = increase.get(RENT_INCREASE.NEW_BASE_RENT);
        Map<String, String> values = new HashMap<>(lease.values());
        values.put("increase.currentRent", LetterFacts.money(current));
        values.put("increase.newRent", LetterFacts.money(next));
        values.put("increase.difference", LetterFacts.money(next.subtract(current)));
        values.put("increase.effectiveDate", LetterFacts.date(increase.get(RENT_INCREASE.EFFECTIVE_DATE)));
        values.put("increase.consentDeadline", LetterFacts.date(increase.get(RENT_INCREASE.CONSENT_DEADLINE)));
        values.put("increase.justification", increase.get(RENT_INCREASE.JUSTIFICATION));
        values.put("increase.indexOldMonth", LetterFacts.month(increase.get(RENT_INCREASE.INDEX_OLD_MONTH)));
        values.put("increase.indexOldValue", LetterFacts.decimal(increase.get(RENT_INCREASE.INDEX_OLD_VALUE), 1));
        values.put("increase.indexNewMonth", LetterFacts.month(increase.get(RENT_INCREASE.INDEX_NEW_MONTH)));
        values.put("increase.indexNewValue", LetterFacts.decimal(increase.get(RENT_INCREASE.INDEX_NEW_VALUE), 1));
        values.put("increase.indexChange", LetterFacts.percentChange(increase.get(RENT_INCREASE.INDEX_OLD_VALUE),
                increase.get(RENT_INCREASE.INDEX_NEW_VALUE)));
        return Optional.of(new LetterData(lease.recipient(), values, lease.leaseId(), null, lease.propertyId(),
                lease.propertyArchived()));
    }

    /** Activated leases of the property that run on the day, for serial letters. */
    List<Long> currentLeases(long propertyId, LocalDate day) {
        return dsl.select(LEASE.ID).from(LEASE)
                .where(LEASE.PROPERTY_ID.eq(propertyId), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(day),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(day)))
                .orderBy(LEASE.REFERENCE).fetch(Record1::value1);
    }

    Optional<Long> propertyOfLease(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(Record1::value1);
    }

    private List<Person> tenants(long leaseId, LocalDate day) {
        List<Record> parties = dsl.select(CONTACT.fields()).select(LEASE_PARTY.VALID_FROM, LEASE_PARTY.VALID_TO)
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(LEASE_PARTY.ID).fetch();
        List<Person> current = new ArrayList<>();
        for (Record r : parties) {
            LocalDate from = r.get(LEASE_PARTY.VALID_FROM);
            LocalDate to = r.get(LEASE_PARTY.VALID_TO);
            if ((from == null || !from.isAfter(day)) && (to == null || !to.isBefore(day))) {
                current.add(person(r));
            }
        }
        return !current.isEmpty() ? current : parties.stream().map(LetterDataRepository::person).toList();
    }

    private BigDecimal baseRent(long leaseId, LocalDate today) {
        return dsl.select(DSL.sum(RENT_COMPONENT.AMOUNT)).from(RENT_COMPONENT)
                .where(RENT_COMPONENT.TYPE.eq("BASE_RENT"), RENT_COMPONENT.RENT_TERM_ID.eq(
                        DSL.select(RENT_TERM.ID).from(RENT_TERM)
                                .where(RENT_TERM.LEASE_ID.eq(leaseId), RENT_TERM.VALID_FROM.le(today))
                                .orderBy(RENT_TERM.VALID_FROM.desc()).limit(1)))
                .fetchOne(Record1::value1);
    }

    private static Recipient recipient(List<Person> persons, Address address) {
        List<String> lines = new ArrayList<>(persons.stream().map(LetterFacts::addressName).toList());
        if (address != null) {
            lines.addAll(address.lines());
        }
        List<String> emails = persons.stream().map(Person::email).filter(e -> e != null && !e.isBlank()).toList();
        List<String> withoutEmail = persons.stream().filter(p -> p.email() == null || p.email().isBlank())
                .map(LetterFacts::plainName).toList();
        return new Recipient(lines, LetterFacts.salutation(persons), emails, withoutEmail);
    }

    private static Person person(Record r) {
        return new Person(r.get(CONTACT.KIND), r.get(CONTACT.SALUTATION), r.get(CONTACT.ACADEMIC_TITLE),
                r.get(CONTACT.FIRST_NAME), r.get(CONTACT.LAST_NAME), r.get(CONTACT.COMPANY_NAME), r.get(CONTACT.EMAIL));
    }
}
