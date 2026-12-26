package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_LINE;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * The owner report appended to the owner statement (requirement 023, decision 79): rent roll with vacancy, arrears,
 * open tickets and lease ends of the next six months, as of a date. Reads the tables of the property, tenancy and
 * tickets modules through jOOQ. Tenant names are shown to the owner, who is the landlord.
 */
@Repository
class OwnerReportRepository {

    private final DSLContext dsl;
    private final PaymentRepository payments;

    OwnerReportRepository(DSLContext dsl, PaymentRepository payments) {
        this.dsl = dsl;
        this.payments = payments;
    }

    /** A let lease (with its units) or a vacant unit; amounts of the current rent term. */
    record RentRollRow(String units, String unitTypes, BigDecimal areaSqm, Long leaseId, String leaseReference,
            String tenants, BigDecimal baseRent, BigDecimal prepayments, BigDecimal overdue) {

        boolean vacant() {
            return leaseId == null;
        }

        @Override
        public String toString() {
            return "RentRollRow[leaseId=" + leaseId + ", redacted]";
        }
    }

    record TicketRow(String title, String status, LocalDate reportedOn) {
    }

    record LeaseEndRow(String leaseReference, String units, LocalDate endDate) {
    }

    /**
     * {@code co2LandlordShare}: CO₂ costs the landlord bore in the utility statements sent in the statement period
     * (CO2KostAufG, requirement 028); they reduced the statement balances.
     */
    record Report(List<RentRollRow> rentRoll, List<TicketRow> tickets, List<LeaseEndRow> leaseEnds,
            BigDecimal co2LandlordShare) {
    }

    /** CO₂ costs the landlord bore in the property's utility statements sent between the days (requirement 028). */
    BigDecimal co2LandlordShare(long propertyId, LocalDate from, LocalDate to) {
        var share = DSL.field("({0} ->> 'co2LandlordShare')::numeric", BigDecimal.class,
                UTILITY_STATEMENT_LINE.HEATING);
        return dsl.select(DSL.coalesce(DSL.sum(share), BigDecimal.ZERO)).from(UTILITY_STATEMENT_LINE)
                .join(UTILITY_STATEMENT).on(UTILITY_STATEMENT.ID.eq(UTILITY_STATEMENT_LINE.STATEMENT_ID))
                .join(LEASE).on(LEASE.ID.eq(UTILITY_STATEMENT.LEASE_ID))
                .where(LEASE.PROPERTY_ID.eq(propertyId), UTILITY_STATEMENT.STATUS.eq("SENT"),
                        UTILITY_STATEMENT.SENT_DATE.between(from, to), UTILITY_STATEMENT_LINE.HEATING.isNotNull())
                .fetchSingle().value1();
    }

    /** Postal data of the letter: organization, property and owner (personal data). */
    record Addresses(String organization, String propertyName, String propertyAddress, String ownerName,
            List<String> ownerAddress) {

        @Override
        public String toString() {
            return "Addresses[redacted]";
        }
    }

    Report report(long propertyId, LocalDate asOf, LocalDate periodFrom, LocalDate periodTo) {
        Map<Long, String[]> units = new LinkedHashMap<>();
        Map<Long, BigDecimal> areas = new LinkedHashMap<>();
        dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, UNIT.AREA_SQM).from(UNIT).join(BUILDING)
                .on(BUILDING.ID.eq(UNIT.BUILDING_ID)).where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(UNIT.NAME, UNIT.ID)
                .forEach(r -> {
                    units.put(r.value1(), new String[] {r.value2(), r.value3()});
                    areas.put(r.value1(), r.value4());
                });
        // Current leases with their units.
        Map<Long, List<Long>> leaseUnits = new LinkedHashMap<>();
        Map<Long, String> references = new LinkedHashMap<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE_UNIT.UNIT_ID).from(LEASE)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE.PROPERTY_ID.eq(propertyId), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(asOf),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(asOf)))
                .orderBy(LEASE.REFERENCE, LEASE_UNIT.UNIT_ID)
                .forEach(r -> {
                    leaseUnits.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value3());
                    references.put(r.value1(), r.value2());
                });
        Map<Long, String> tenants = dsl.select(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(leaseUnits.keySet()), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(asOf)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(asOf)))
                .orderBy(CONTACT.DISPLAY_NAME)
                .fetchGroups(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> String.join("; ", e.getValue())));
        Map<Long, BigDecimal> overdue = new LinkedHashMap<>();
        if (!leaseUnits.isEmpty()) {
            payments.openCharges(CHARGE.LEASE_ID.in(leaseUnits.keySet())).forEach((lease, charges) -> overdue.put(
                    lease, charges.stream().filter(c -> c.open().signum() > 0 && c.dueDate().isBefore(asOf))
                            .map(OpenCharge::open).reduce(BigDecimal.ZERO, BigDecimal::add)));
        }

        List<RentRollRow> rows = new ArrayList<>();
        java.util.Set<Long> let = new java.util.HashSet<>();
        leaseUnits.forEach((lease, ids) -> {
            let.addAll(ids);
            BigDecimal[] rent = currentRent(lease, asOf);
            rows.add(new RentRollRow(names(ids, units, 0), names(ids, units, 1), area(ids, areas), lease,
                    references.get(lease), tenants.getOrDefault(lease, ""), rent[0], rent[1],
                    overdue.getOrDefault(lease, BigDecimal.ZERO)));
        });
        units.forEach((id, unit) -> {
            if (!let.contains(id)) {
                rows.add(new RentRollRow(unit[0], unit[1], areas.get(id), null, null, null, null, null, null));
            }
        });

        List<TicketRow> tickets = dsl.select(TICKET.TITLE, TICKET.STATUS, TICKET.CREATED_AT).from(TICKET)
                .where(TICKET.PROPERTY_ID.eq(propertyId), TICKET.STATUS.in("NEW", "IN_PROGRESS", "WAITING"))
                .orderBy(TICKET.CREATED_AT)
                .fetch(r -> new TicketRow(r.value1(), r.value2(), BusinessDays.dayOf(r.value3())));
        List<LeaseEndRow> ends = new ArrayList<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE.END_DATE).from(LEASE)
                .where(LEASE.PROPERTY_ID.eq(propertyId), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.END_DATE.between(asOf, asOf.plusMonths(6)))
                .orderBy(LEASE.END_DATE)
                .forEach(r -> ends.add(new LeaseEndRow(r.value2(),
                        names(leaseUnits.getOrDefault(r.value1(), List.of()), units, 0), r.value3())));
        return new Report(rows, tickets, ends, co2LandlordShare(propertyId, periodFrom, periodTo));
    }

    /** Base rent and prepayments of the lease's rent term valid on the date. */
    private BigDecimal[] currentRent(long leaseId, LocalDate asOf) {
        Optional<Long> term = dsl.select(RENT_TERM.ID).from(RENT_TERM)
                .where(RENT_TERM.LEASE_ID.eq(leaseId), RENT_TERM.VALID_FROM.le(asOf))
                .orderBy(RENT_TERM.VALID_FROM.desc(), RENT_TERM.ID.desc()).limit(1)
                .fetchOptional(Record1::value1);
        BigDecimal base = BigDecimal.ZERO;
        BigDecimal prepayments = BigDecimal.ZERO;
        if (term.isPresent()) {
            for (var c : dsl.selectFrom(RENT_COMPONENT).where(RENT_COMPONENT.RENT_TERM_ID.eq(term.get())).fetch()) {
                switch (c.getType()) {
                    case "BASE_RENT" -> base = base.add(c.getAmount());
                    case "UTILITY_PREPAYMENT", "HEATING_PREPAYMENT" -> prepayments = prepayments.add(c.getAmount());
                    default -> {
                        // Other components are not shown separately in the rent roll.
                    }
                }
            }
        }
        return new BigDecimal[] {base, prepayments};
    }

    private static String names(List<Long> ids, Map<Long, String[]> units, int field) {
        return ids.stream().map(units::get).filter(java.util.Objects::nonNull).map(u -> u[field])
                .distinct().collect(Collectors.joining(", "));
    }

    private static BigDecimal area(List<Long> ids, Map<Long, BigDecimal> areas) {
        return ids.stream().map(areas::get).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    Addresses addresses(long propertyId, long ownerContactId) {
        var property = dsl.select(ORGANIZATION.NAME, ORGANIZATION.SENDER_NAME, PROPERTY.NAME, PROPERTY.STREET,
                        PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY)
                .from(PROPERTY).crossJoin(ORGANIZATION).where(PROPERTY.ID.eq(propertyId)).fetchSingle();
        var owner = dsl.selectFrom(CONTACT).where(CONTACT.ID.eq(ownerContactId)).fetchSingle();
        String name = owner.getCompanyName() != null ? owner.getCompanyName()
                : String.join(" ", java.util.stream.Stream.of(owner.getAcademicTitle(), owner.getFirstName(),
                        owner.getLastName()).filter(java.util.Objects::nonNull).toList());
        List<String> address = dsl.selectFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(ownerContactId), CONTACT_ADDRESS.TYPE.eq("CURRENT"))
                .orderBy(CONTACT_ADDRESS.VALID_FROM.desc().nullsLast(), CONTACT_ADDRESS.ID.desc()).limit(1)
                .fetchOptional(a -> List.of(a.getStreet() + " " + a.getHouseNumber(),
                        a.getZipCode() + " " + a.getCity()))
                .orElse(List.of());
        String organization = property.value2() != null ? property.value2() : property.value1();
        return new Addresses(organization, property.value3(),
                property.value4() + " " + property.value5() + ", " + property.value6() + " " + property.value7(),
                name, address);
    }

    /** The organization's name for texts (sender name if set). */
    String organizationName() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME)).from(ORGANIZATION)
                .fetchSingle(Record1::value1);
    }
}
