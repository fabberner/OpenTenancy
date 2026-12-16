package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DEPOSIT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.OCCUPANCY_PERIOD;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_TERM;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Parties, rent terms with components, deposit and occupancy of leases. Requires the tenant to be bound (row-level
 * security); audit fields and version: ADR-013. Every method is scoped to one lease.
 */
@Repository
class LeasePartsRepository {

    private final DSLContext dsl;

    LeasePartsRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    // Parties

    List<LeaseParty> parties(long leaseId) {
        return dsl.select(LEASE_PARTY.fields()).select(CONTACT.DISPLAY_NAME)
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId))
                .orderBy(LEASE_PARTY.ROLE.desc(), DSL.lower(CONTACT.DISPLAY_NAME), LEASE_PARTY.ID)
                .fetch(LeasePartsRepository::toParty);
    }

    Optional<LeaseParty> party(long leaseId, long partyId) {
        return parties(leaseId).stream().filter(p -> p.id() == partyId).findFirst();
    }

    long insertParty(long leaseId, long contactId, PartyRole role, LocalDate validFrom, LocalDate validTo) {
        return dsl.insertInto(LEASE_PARTY)
                .set(LEASE_PARTY.LEASE_ID, leaseId)
                .set(LEASE_PARTY.CONTACT_ID, contactId)
                .set(LEASE_PARTY.ROLE, role.name())
                .set(LEASE_PARTY.VALID_FROM, validFrom)
                .set(LEASE_PARTY.VALID_TO, validTo)
                .returning(LEASE_PARTY.ID).fetchSingle(LEASE_PARTY.ID);
    }

    boolean updateParty(long leaseId, long partyId, int expectedVersion, long contactId, PartyRole role,
            LocalDate validFrom, LocalDate validTo) {
        return dsl.update(LEASE_PARTY)
                .set(LEASE_PARTY.CONTACT_ID, contactId)
                .set(LEASE_PARTY.ROLE, role.name())
                .set(LEASE_PARTY.VALID_FROM, validFrom)
                .set(LEASE_PARTY.VALID_TO, validTo)
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ID.eq(partyId),
                        LEASE_PARTY.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean deleteParty(long leaseId, long partyId, int expectedVersion) {
        return dsl.deleteFrom(LEASE_PARTY).where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ID.eq(partyId),
                LEASE_PARTY.VERSION.eq(expectedVersion)).execute() == 1;
    }

    // Rent terms

    /** Terms ordered by start, each ending the day before the next one. */
    List<RentTerm> terms(long leaseId) {
        return terms(dsl, RENT_TERM.LEASE_ID.eq(leaseId)).getOrDefault(leaseId, List.of());
    }

    Optional<RentTerm> term(long leaseId, long termId) {
        return terms(leaseId).stream().filter(t -> t.id() == termId).findFirst();
    }

    long insertTerm(long leaseId, LocalDate validFrom, RentTermReason reason, String justification,
            List<RentComponent> components) {
        long id = dsl.insertInto(RENT_TERM)
                .set(RENT_TERM.LEASE_ID, leaseId)
                .set(RENT_TERM.VALID_FROM, validFrom)
                .set(RENT_TERM.REASON, reason.name())
                .set(RENT_TERM.JUSTIFICATION, justification)
                .returning(RENT_TERM.ID).fetchSingle(RENT_TERM.ID);
        insertComponents(id, components);
        return id;
    }

    /** Changes the term and replaces its components; the term's version changes in any case. */
    boolean updateTerm(long leaseId, long termId, int expectedVersion, LocalDate validFrom, RentTermReason reason,
            String justification, List<RentComponent> components) {
        boolean updated = dsl.update(RENT_TERM)
                .set(RENT_TERM.VALID_FROM, validFrom)
                .set(RENT_TERM.REASON, reason.name())
                .set(RENT_TERM.JUSTIFICATION, justification)
                .where(RENT_TERM.LEASE_ID.eq(leaseId), RENT_TERM.ID.eq(termId), RENT_TERM.VERSION.eq(expectedVersion))
                .execute() == 1;
        if (updated) {
            dsl.deleteFrom(RENT_COMPONENT).where(RENT_COMPONENT.RENT_TERM_ID.eq(termId)).execute();
            insertComponents(termId, components);
        }
        return updated;
    }

    /** Moves the initial term to a new start date of the lease. */
    void moveInitialTerm(long leaseId, LocalDate startDate) {
        dsl.update(RENT_TERM).set(RENT_TERM.VALID_FROM, startDate)
                .where(RENT_TERM.LEASE_ID.eq(leaseId), RENT_TERM.REASON.eq(RentTermReason.INITIAL.name()))
                .execute();
    }

    boolean deleteTerm(long leaseId, long termId, int expectedVersion) {
        return dsl.deleteFrom(RENT_TERM).where(RENT_TERM.LEASE_ID.eq(leaseId), RENT_TERM.ID.eq(termId),
                RENT_TERM.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** Terms of several leases by lease ID, each list ordered by start with derived ends. */
    static Map<Long, List<RentTerm>> terms(DSLContext dsl, Condition condition) {
        Map<Long, List<Record>> rows = new LinkedHashMap<>();
        Map<Long, List<RentComponent>> components = new HashMap<>();
        dsl.select(RENT_TERM.fields()).select(RENT_COMPONENT.fields())
                .from(RENT_TERM).leftJoin(RENT_COMPONENT).on(RENT_COMPONENT.RENT_TERM_ID.eq(RENT_TERM.ID))
                .where(condition)
                .orderBy(RENT_TERM.LEASE_ID, RENT_TERM.VALID_FROM, RENT_COMPONENT.TYPE, RENT_COMPONENT.ID)
                .forEach(r -> {
                    long termId = r.get(RENT_TERM.ID);
                    List<Record> leaseRows = rows.computeIfAbsent(r.get(RENT_TERM.LEASE_ID), k -> new ArrayList<>());
                    if (leaseRows.isEmpty() || leaseRows.getLast().get(RENT_TERM.ID) != termId) {
                        leaseRows.add(r);
                    }
                    List<RentComponent> termComponents = components.computeIfAbsent(termId, k -> new ArrayList<>());
                    if (r.get(RENT_COMPONENT.ID) != null) {
                        termComponents.add(new RentComponent(RentComponentType.valueOf(r.get(RENT_COMPONENT.TYPE)),
                                r.get(RENT_COMPONENT.AMOUNT), r.get(RENT_COMPONENT.DESCRIPTION)));
                    }
                });
        Map<Long, List<RentTerm>> result = new HashMap<>();
        rows.forEach((leaseId, leaseRows) -> {
            List<RentTerm> terms = new ArrayList<>();
            for (int i = 0; i < leaseRows.size(); i++) {
                Record r = leaseRows.get(i);
                LocalDate validTo = i + 1 < leaseRows.size()
                        ? leaseRows.get(i + 1).get(RENT_TERM.VALID_FROM).minusDays(1) : null;
                terms.add(new RentTerm(r.get(RENT_TERM.ID), r.get(RENT_TERM.VALID_FROM), validTo,
                        RentTermReason.valueOf(r.get(RENT_TERM.REASON)), r.get(RENT_TERM.JUSTIFICATION),
                        components.getOrDefault(r.get(RENT_TERM.ID), List.of()), r.get(RENT_TERM.VERSION)));
            }
            result.put(leaseId, List.copyOf(terms));
        });
        return result;
    }

    private void insertComponents(long termId, List<RentComponent> components) {
        for (RentComponent c : components) {
            dsl.insertInto(RENT_COMPONENT)
                    .set(RENT_COMPONENT.RENT_TERM_ID, termId)
                    .set(RENT_COMPONENT.TYPE, c.type().name())
                    .set(RENT_COMPONENT.AMOUNT, c.amount())
                    .set(RENT_COMPONENT.DESCRIPTION, c.description())
                    .execute();
        }
    }

    // Deposit

    Optional<VersionedDeposit> deposit(long leaseId) {
        return dsl.selectFrom(DEPOSIT).where(DEPOSIT.LEASE_ID.eq(leaseId)).fetchOptional(r -> new VersionedDeposit(
                new Deposit(DepositType.valueOf(r.getType()), r.getAmount(), r.getInstitute(), r.getAccountIban(),
                        r.getReceivedDate(), r.getReturnedDate(), r.getReturnedAmount(), r.getInstalments().intValue()),
                r.getVersion()));
    }

    /** The deposit with its version (optimistic locking, ADR-013). */
    record VersionedDeposit(Deposit deposit, int version) {
    }

    void insertDeposit(long leaseId, Deposit d) {
        dsl.insertInto(DEPOSIT).set(DEPOSIT.LEASE_ID, leaseId).set(depositValues(d)).execute();
    }

    boolean updateDeposit(long leaseId, int expectedVersion, Deposit d) {
        return dsl.update(DEPOSIT).set(depositValues(d))
                .where(DEPOSIT.LEASE_ID.eq(leaseId), DEPOSIT.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean deleteDeposit(long leaseId, int expectedVersion) {
        return dsl.deleteFrom(DEPOSIT).where(DEPOSIT.LEASE_ID.eq(leaseId), DEPOSIT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    private static Map<Field<?>, Object> depositValues(Deposit d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(DEPOSIT.TYPE, d.type().name());
        values.put(DEPOSIT.AMOUNT, d.amount());
        values.put(DEPOSIT.INSTITUTE, d.institute());
        values.put(DEPOSIT.ACCOUNT_IBAN, d.accountIban());
        values.put(DEPOSIT.RECEIVED_DATE, d.receivedDate());
        values.put(DEPOSIT.RETURNED_DATE, d.returnedDate());
        values.put(DEPOSIT.RETURNED_AMOUNT, d.returnedAmount());
        values.put(DEPOSIT.INSTALMENTS, (short) d.instalments());
        return values;
    }

    // Occupancy

    /** Periods ordered by start, each ending the day before the next one. */
    List<OccupancyPeriod> occupancy(long leaseId) {
        List<Record> rows = new ArrayList<>(dsl.selectFrom(OCCUPANCY_PERIOD)
                .where(OCCUPANCY_PERIOD.LEASE_ID.eq(leaseId)).orderBy(OCCUPANCY_PERIOD.VALID_FROM).fetch());
        List<OccupancyPeriod> periods = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Record r = rows.get(i);
            LocalDate validTo = i + 1 < rows.size()
                    ? rows.get(i + 1).get(OCCUPANCY_PERIOD.VALID_FROM).minusDays(1) : null;
            periods.add(new OccupancyPeriod(r.get(OCCUPANCY_PERIOD.ID), r.get(OCCUPANCY_PERIOD.VALID_FROM), validTo,
                    r.get(OCCUPANCY_PERIOD.NUMBER_OF_PERSONS), r.get(OCCUPANCY_PERIOD.VERSION)));
        }
        return List.copyOf(periods);
    }

    long insertOccupancy(long leaseId, LocalDate validFrom, int persons) {
        return dsl.insertInto(OCCUPANCY_PERIOD)
                .set(OCCUPANCY_PERIOD.LEASE_ID, leaseId)
                .set(OCCUPANCY_PERIOD.VALID_FROM, validFrom)
                .set(OCCUPANCY_PERIOD.NUMBER_OF_PERSONS, persons)
                .returning(OCCUPANCY_PERIOD.ID).fetchSingle(OCCUPANCY_PERIOD.ID);
    }

    boolean updateOccupancy(long leaseId, long periodId, int expectedVersion, LocalDate validFrom, int persons) {
        return dsl.update(OCCUPANCY_PERIOD)
                .set(OCCUPANCY_PERIOD.VALID_FROM, validFrom)
                .set(OCCUPANCY_PERIOD.NUMBER_OF_PERSONS, persons)
                .where(OCCUPANCY_PERIOD.LEASE_ID.eq(leaseId), OCCUPANCY_PERIOD.ID.eq(periodId),
                        OCCUPANCY_PERIOD.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Moves the first period from the old to the new start date of the lease. */
    void moveFirstOccupancy(long leaseId, LocalDate oldStart, LocalDate newStart) {
        dsl.update(OCCUPANCY_PERIOD).set(OCCUPANCY_PERIOD.VALID_FROM, newStart)
                .where(OCCUPANCY_PERIOD.LEASE_ID.eq(leaseId), OCCUPANCY_PERIOD.VALID_FROM.eq(oldStart)).execute();
    }

    boolean deleteOccupancy(long leaseId, long periodId, int expectedVersion) {
        return dsl.deleteFrom(OCCUPANCY_PERIOD).where(OCCUPANCY_PERIOD.LEASE_ID.eq(leaseId),
                OCCUPANCY_PERIOD.ID.eq(periodId), OCCUPANCY_PERIOD.VERSION.eq(expectedVersion)).execute() == 1;
    }

    static LeaseParty toParty(Record r) {
        return new LeaseParty(r.get(LEASE_PARTY.ID), r.get(LEASE_PARTY.CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                PartyRole.valueOf(r.get(LEASE_PARTY.ROLE)), r.get(LEASE_PARTY.VALID_FROM), r.get(LEASE_PARTY.VALID_TO),
                r.get(LEASE_PARTY.VERSION));
    }
}
