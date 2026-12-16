package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_CONTRACT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Leases and the units they cover. Requires the tenant to be bound (row-level security); audit fields and version:
 * ADR-013. Reads names from the tables of the property and contacts modules; the composite foreign keys keep
 * everything in one organization.
 */
@Repository
class LeaseRepository {

    private static final char LIKE_ESCAPE = '\\';

    /** Name of the first tenant, for sorting. */
    private static final Field<String> FIRST_TENANT = DSL.field(DSL.select(DSL.min(DSL.lower(CONTACT.DISPLAY_NAME)))
            .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
            .where(LEASE_PARTY.LEASE_ID.eq(LEASE.ID), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name())));

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "property", DSL.lower(PROPERTY.NAME),
            "startDate", LEASE.START_DATE,
            "endDate", LEASE.END_DATE,
            "reference", LEASE.REFERENCE,
            "tenant", FIRST_TENANT), "property", LEASE.ID);

    private final DSLContext dsl;

    LeaseRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Leases matching the search text (reference, property, unit, tenant), status and property. */
    PageResponse<LeaseSummary> list(PageQuery query, LeaseStatus status, Long propertyId, LocalDate today) {
        return list(query, status == null ? List.of() : List.of(status), propertyId == null ? List.of()
                : List.of(propertyId), today);
    }

    /** As above with several statuses and properties (any of them; empty: all). */
    PageResponse<LeaseSummary> list(PageQuery query, List<LeaseStatus> statuses, List<Long> propertyIds,
            LocalDate today) {
        List<Condition> conditions = new ArrayList<>();
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(
                    LEASE.REFERENCE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    DSL.exists(DSL.selectOne().from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                            .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID), UNIT.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE))),
                    DSL.exists(DSL.selectOne().from(LEASE_PARTY).join(CONTACT)
                            .on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                            .where(LEASE_PARTY.LEASE_ID.eq(LEASE.ID),
                                    CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE)))));
        }
        if (!statuses.isEmpty()) {
            conditions.add(DSL.or(statuses.stream().map(s -> statusCondition(s, today)).toList()));
        }
        if (!propertyIds.isEmpty()) {
            conditions.add(LEASE.PROPERTY_ID.in(propertyIds));
        }
        Condition where = DSL.and(conditions);
        List<Lease> leases = select().where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(LeaseRepository::toLease);
        long total = dsl.fetchCount(dsl.select(LEASE.ID).from(LEASE).join(PROPERTY)
                .on(PROPERTY.ID.eq(LEASE.PROPERTY_ID)).where(where));
        return PageResponse.of(summaries(leases, today), query, total);
    }

    /** All leases of a property, newest first. */
    List<LeaseSummary> findByProperty(long propertyId, LocalDate today) {
        return summaries(select().where(LEASE.PROPERTY_ID.eq(propertyId))
                .orderBy(LEASE.START_DATE.desc(), LEASE.ID).fetch(LeaseRepository::toLease), today);
    }

    /** All leases covering the unit, newest first (requirement 058). */
    List<LeaseSummary> findByUnit(long unitId, LocalDate today) {
        return summaries(select().where(DSL.exists(DSL.selectOne().from(LEASE_UNIT)
                        .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID), LEASE_UNIT.UNIT_ID.eq(unitId))))
                .orderBy(LEASE.START_DATE.desc(), LEASE.ID).fetch(LeaseRepository::toLease), today);
    }

    boolean unitExists(long unitId) {
        return dsl.fetchExists(UNIT, UNIT.ID.eq(unitId));
    }

    /** All leases the contact is a party of, newest first. */
    List<LeaseSummary> findByContact(long contactId, LocalDate today) {
        return summaries(select().where(DSL.exists(DSL.selectOne().from(LEASE_PARTY)
                        .where(LEASE_PARTY.LEASE_ID.eq(LEASE.ID), LEASE_PARTY.CONTACT_ID.eq(contactId))))
                .orderBy(LEASE.START_DATE.desc(), LEASE.ID).fetch(LeaseRepository::toLease), today);
    }

    /** Activated leases (all, or the given ones) with what identifies their payers. */
    List<LeasePayer> payers(Collection<Long> leaseIds, LocalDate today) {
        Condition scope = leaseIds == null ? LEASE.ACTIVATED_AT.isNotNull() : LEASE.ID.in(leaseIds);
        List<Lease> found = select().where(scope).orderBy(LEASE.ID).fetch(LeaseRepository::toLease);
        List<Long> ids = found.stream().map(Lease::id).toList();
        Map<Long, List<String>> ibans = new HashMap<>();
        dsl.selectDistinct(LEASE_PARTY.LEASE_ID, BANK_ACCOUNT.IBAN).from(LEASE_PARTY)
                .join(BANK_ACCOUNT).on(BANK_ACCOUNT.CONTACT_ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(ids), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()))
                .forEach(r -> ibans.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        return summaries(found, today).stream().map(s -> new LeasePayer(s.lease().id(), s.lease().reference(),
                s.lease().propertyId(), s.lease().propertyName(), s.unitNames(), s.tenantNames(),
                ibans.getOrDefault(s.lease().id(), List.of()), s.currentRent())).toList();
    }

    /** Activated leases that have started and have not ended, with their summaries. */
    List<LeaseSummary> findActiveSummaries(LocalDate today) {
        return summaries(select().where(LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(today),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)))
                .orderBy(LEASE.ID).fetch(LeaseRepository::toLease), today);
    }

    List<Long> activatedIds() {
        return dsl.select(LEASE.ID).from(LEASE).where(LEASE.ACTIVATED_AT.isNotNull()).orderBy(LEASE.ID)
                .fetch(LEASE.ID);
    }

    Optional<Lease> find(long id) {
        return select().where(LEASE.ID.eq(id)).fetchOptional(LeaseRepository::toLease);
    }

    List<LeaseUnit> units(long leaseId) {
        return dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, BUILDING.NAME, UNIT.AREA_SQM)
                .from(LEASE_UNIT)
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId))
                .orderBy(DSL.lower(UNIT.NAME), UNIT.ID)
                .fetch(r -> new LeaseUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    long insert(long propertyId, LeaseData data) {
        Map<Field<?>, Object> values = values(data);
        values.put(LEASE.PROPERTY_ID, propertyId);
        return dsl.insertInto(LEASE).set(values).returning(LEASE.ID).fetchSingle(LEASE.ID);
    }

    /** False if the lease does not exist or has a different version. */
    boolean update(long id, int expectedVersion, LeaseData data) {
        return dsl.update(LEASE).set(values(data))
                .where(LEASE.ID.eq(id), LEASE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Sets the end of the lease (a tenant's notice, requirement 171); false on a version conflict. */
    boolean setEndDate(long id, int expectedVersion, LocalDate endDate) {
        return dsl.update(LEASE).set(LEASE.END_DATE, endDate)
                .where(LEASE.ID.eq(id), LEASE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** The clauses of the newest generated lease contract (requirement 065), e.g. FIXED_TERM; empty without one. */
    Set<String> contractClauses(long leaseId) {
        String clauses = dsl.select(LEASE_CONTRACT.CLAUSES.cast(String.class)).from(LEASE_CONTRACT)
                .where(LEASE_CONTRACT.LEASE_ID.eq(leaseId))
                .orderBy(LEASE_CONTRACT.ID.desc()).limit(1)
                .fetchOptional(Record1::value1).orElse(null);
        Set<String> found = new HashSet<>();
        if (clauses != null) {
            for (LeaseContractClause clause : LeaseContractClause.values()) {
                if (clauses.contains("\"" + clause.name() + "\"")) {
                    found.add(clause.name());
                }
            }
        }
        return found;
    }

    /** Activates the draft and gives it its payment reference. */
    boolean activate(long id, int expectedVersion) {
        return dsl.update(LEASE)
                .set(LEASE.ACTIVATED_AT, DSL.currentOffsetDateTime())
                .set(LEASE.REFERENCE, DSL.concat(DSL.inline("M-"), DSL.lpad(LEASE.ID.cast(String.class), 6, "0")))
                .where(LEASE.ID.eq(id), LEASE.VERSION.eq(expectedVersion), LEASE.ACTIVATED_AT.isNull())
                .execute() == 1;
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(LEASE).where(LEASE.ID.eq(id), LEASE.VERSION.eq(expectedVersion)).execute() == 1;
    }

    void replaceUnits(long leaseId, Collection<Long> unitIds) {
        dsl.deleteFrom(LEASE_UNIT).where(LEASE_UNIT.LEASE_ID.eq(leaseId), LEASE_UNIT.UNIT_ID.notIn(unitIds)).execute();
        for (long unitId : unitIds) {
            dsl.insertInto(LEASE_UNIT).set(LEASE_UNIT.LEASE_ID, leaseId).set(LEASE_UNIT.UNIT_ID, unitId)
                    .onConflictDoNothing().execute();
        }
    }

    /** Locks the lease row until the end of the transaction (changes of its parts are checked against it). */
    void lock(long leaseId) {
        dsl.select(LEASE.ID).from(LEASE).where(LEASE.ID.eq(leaseId)).forNoKeyUpdate().fetch();
    }

    /** Locks the units, so concurrent activations cannot both pass the overlap check. */
    void lockUnits(Collection<Long> unitIds) {
        dsl.select(UNIT.ID).from(UNIT).where(UNIT.ID.in(unitIds)).orderBy(UNIT.ID).forNoKeyUpdate().fetch();
    }

    /** Whether another activated lease covers one of the units on a day of the period (both ends inclusive). */
    boolean overlaps(long leaseId, Collection<Long> unitIds, LocalDate start, LocalDate end) {
        Condition startsBeforeEnd = end == null ? DSL.noCondition() : LEASE.START_DATE.le(end);
        Condition endsAfterStart = LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(start));
        return dsl.fetchExists(DSL.selectOne().from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE.ID.ne(leaseId), LEASE.ACTIVATED_AT.isNotNull(), LEASE_UNIT.UNIT_ID.in(unitIds),
                        startsBeforeEnd, endsAfterStart));
    }

    /** Whether all units belong to the property (and to this organization). */
    boolean unitsOfProperty(long propertyId, Collection<Long> unitIds) {
        return dsl.fetchCount(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.in(unitIds), BUILDING.PROPERTY_ID.eq(propertyId))) == unitIds.size();
    }

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    private List<LeaseSummary> summaries(List<Lease> leases, LocalDate today) {
        List<Long> ids = leases.stream().map(Lease::id).toList();
        Map<Long, List<String>> unitNames = new HashMap<>();
        dsl.select(LEASE_UNIT.LEASE_ID, UNIT.NAME).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.in(ids)).orderBy(DSL.lower(UNIT.NAME))
                .forEach(r -> unitNames.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        Map<Long, List<LeaseParty>> tenants = new HashMap<>();
        dsl.select(LEASE_PARTY.fields()).select(CONTACT.DISPLAY_NAME).from(LEASE_PARTY).join(CONTACT)
                .on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(ids), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()))
                .orderBy(DSL.lower(CONTACT.DISPLAY_NAME))
                .forEach(r -> tenants.computeIfAbsent(r.get(LEASE_PARTY.LEASE_ID), k -> new ArrayList<>())
                        .add(LeasePartsRepository.toParty(r)));
        Map<Long, List<RentTerm>> terms = LeasePartsRepository.terms(dsl, RENT_TERM.LEASE_ID.in(ids));
        return leases.stream().map(lease -> new LeaseSummary(lease,
                unitNames.getOrDefault(lease.id(), List.of()),
                tenantNames(tenants.getOrDefault(lease.id(), List.of()), lease, today),
                currentRent(terms.getOrDefault(lease.id(), List.of()), today))).toList();
    }

    /** Tenants valid today; if there is none (e.g. an ended lease), all tenants. */
    private static List<String> tenantNames(List<LeaseParty> tenants, Lease lease, LocalDate today) {
        LocalDate day = lease.covers(today) ? today : lease.data().startDate();
        List<String> current = tenants.stream().filter(p -> p.validOn(day)).map(LeaseParty::contactName).toList();
        return current.isEmpty() ? tenants.stream().map(LeaseParty::contactName).toList() : current;
    }

    /** Total of the term valid today; before the start the first term, after the end the last one. */
    static BigDecimal currentRent(List<RentTerm> terms, LocalDate today) {
        if (terms.isEmpty()) {
            return null;
        }
        return terms.stream().filter(t -> t.validOn(today)).findFirst()
                .or(() -> terms.getFirst().validFrom().isAfter(today) ? Optional.of(terms.getFirst())
                        : Optional.of(terms.getLast()))
                .map(RentTerm::total).orElse(null);
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(LEASE.fields()).select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT)
                .from(LEASE)
                .join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID));
    }

    private static Condition statusCondition(LeaseStatus status, LocalDate today) {
        Condition activated = LEASE.ACTIVATED_AT.isNotNull();
        Condition started = LEASE.START_DATE.le(today);
        return switch (status) {
            case DRAFT -> LEASE.ACTIVATED_AT.isNull();
            case FUTURE -> activated.and(LEASE.START_DATE.gt(today));
            case ACTIVE -> activated.and(started).and(LEASE.END_DATE.isNull());
            case TERMINATED -> activated.and(started).and(LEASE.END_DATE.ge(today));
            case ENDED -> activated.and(LEASE.END_DATE.lt(today));
        };
    }

    /** All changeable columns, including nulls. */
    private static Map<Field<?>, Object> values(LeaseData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(LEASE.USAGE, d.usage().name());
        values.put(LEASE.CONTRACT_DATE, d.contractDate());
        values.put(LEASE.START_DATE, d.startDate());
        values.put(LEASE.END_DATE, d.endDate());
        values.put(LEASE.NOTICE_PERIOD_MONTHS, d.noticePeriodMonths());
        values.put(LEASE.HANDOVER_OF_KEYS_DATE, d.handoverOfKeysDate());
        values.put(LEASE.MOVE_IN_DATE, d.moveInDate());
        values.put(LEASE.MOVE_OUT_DATE, d.moveOutDate());
        values.put(LEASE.KEY_RETURN_DATE, d.keyReturnDate());
        values.put(LEASE.RENT_TYPE, d.rentType().name());
        values.put(LEASE.DESCRIPTION, d.description());
        values.put(LEASE.INDEX_BASE_MONTH, d.indexBaseMonth());
        values.put(LEASE.INDEX_BASE_VALUE, d.indexBaseValue());
        values.put(LEASE.RENT_DUE_RULE, d.rentDueRule() == null ? null : d.rentDueRule().name());
        values.put(LEASE.RENT_DUE_DAY, d.rentDueDay() == null ? null : d.rentDueDay().shortValue());
        return values;
    }

    private static Lease toLease(Record r) {
        LeaseData data = new LeaseData(LeaseUsage.valueOf(r.get(LEASE.USAGE)), r.get(LEASE.CONTRACT_DATE),
                r.get(LEASE.START_DATE), r.get(LEASE.END_DATE), r.get(LEASE.NOTICE_PERIOD_MONTHS),
                r.get(LEASE.HANDOVER_OF_KEYS_DATE), r.get(LEASE.MOVE_IN_DATE), r.get(LEASE.MOVE_OUT_DATE),
                r.get(LEASE.KEY_RETURN_DATE), RentType.valueOf(r.get(LEASE.RENT_TYPE)), r.get(LEASE.DESCRIPTION),
                r.get(LEASE.INDEX_BASE_MONTH), r.get(LEASE.INDEX_BASE_VALUE),
                r.get(LEASE.RENT_DUE_RULE) == null ? null : RentDueRule.valueOf(r.get(LEASE.RENT_DUE_RULE)),
                r.get(LEASE.RENT_DUE_DAY) == null ? null : r.get(LEASE.RENT_DUE_DAY).intValue());
        return new Lease(r.get(LEASE.ID), r.get(LEASE.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(PROPERTY.ARCHIVED_AT) != null, r.get(LEASE.REFERENCE), data,
                r.get(LEASE.ACTIVATED_AT) == null ? null : r.get(LEASE.ACTIVATED_AT).toInstant(),
                r.get(LEASE.VERSION));
    }
}
