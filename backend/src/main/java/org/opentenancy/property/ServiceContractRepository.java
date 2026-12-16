package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT_AMOUNT;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT_SCOPE;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.property.ContractTerms.NoticeTo;
import org.opentenancy.property.ContractTerms.NoticeUnit;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Service contracts with their scope, amounts and documents (requirement 174). Requires the tenant to be bound. */
@Repository
class ServiceContractRepository {

    /** Period of an amount. */
    enum AmountPeriod {
        MONTH(1),
        QUARTER(3),
        HALF_YEAR(6),
        YEAR(12);

        final int months;

        AmountPeriod(int months) {
            this.months = months;
        }
    }

    enum Status {
        RUNNING,
        NOTICE_GIVEN,
        ENDED
    }

    /** The changeable data of a contract. */
    record ContractData(long propertyId, long contactId, String subject, String trade, String contractNumber,
            Long costTypeId, boolean apportionable, LocalDate startDate, LocalDate endDate, Integer minimumTermMonths,
            int renewalMonths, Integer noticeAmount, NoticeUnit noticeUnit, NoticeTo noticeTo, String notes) {

        ContractTerms terms() {
            return new ContractTerms(startDate, endDate, minimumTermMonths, renewalMonths, noticeAmount, noticeUnit,
                    noticeTo);
        }
    }

    record Amount(long id, LocalDate validFrom, BigDecimal amount, AmountPeriod period, int version) {
    }

    record ScopePlace(Long buildingId, Long unitId, String name) {
    }

    record ContractDocument(long id, String fileName, String category, LocalDate validUntil) {
    }

    record Contract(long id, ContractData data, String propertyName, String contactName, String costTypeName,
            LocalDate noticeDate, List<ScopePlace> scope, List<Amount> amounts, int version) {

        /** The amount valid on the day: the newest one that started on or before it. */
        Optional<Amount> amountOn(LocalDate day) {
            return amounts.stream().filter(a -> !a.validFrom().isAfter(day)).reduce((a, b) -> b);
        }

        @Override
        public String toString() {
            return "Contract[id=" + id + ", redacted]";
        }
    }

    record Filter(Long propertyId, Long contactId, String trade, Status status, LocalDate today) {
    }

    /** The day the contract ends without notice, in SQL (as {@link ContractTerms#endWithoutNotice()}). */
    private static final Field<LocalDate> END_WITHOUT_NOTICE = DSL.field(
            "coalesce({0}, case when {1} is not null and {2} = 0 then ({3} + make_interval(months => {1}) "
                    + "- interval '1 day')::date end)", LocalDate.class, SERVICE_CONTRACT.END_DATE,
            SERVICE_CONTRACT.MINIMUM_TERM_MONTHS, SERVICE_CONTRACT.RENEWAL_MONTHS, SERVICE_CONTRACT.START_DATE);

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "subject", DSL.lower(SERVICE_CONTRACT.SUBJECT),
            "provider", DSL.lower(CONTACT.DISPLAY_NAME),
            "property", DSL.lower(PROPERTY.NAME),
            "startDate", SERVICE_CONTRACT.START_DATE), "subject", SERVICE_CONTRACT.ID);

    private final DSLContext dsl;

    ServiceContractRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    PageResponse<Contract> list(Filter filter, PageQuery query) {
        Condition where = conditions(filter, query);
        List<Long> ids = dsl.select(SERVICE_CONTRACT.ID).from(SERVICE_CONTRACT)
                .join(CONTACT).on(CONTACT.ID.eq(SERVICE_CONTRACT.CONTACT_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(SERVICE_CONTRACT.PROPERTY_ID))
                .where(where).orderBy(SORT.orderBy(query.sort())).limit(query.size()).offset(query.offset())
                .fetch(SERVICE_CONTRACT.ID);
        Map<Long, Contract> byId = new HashMap<>();
        fetch(SERVICE_CONTRACT.ID.in(ids)).forEach(c -> byId.put(c.id(), c));
        int total = dsl.fetchCount(dsl.selectOne().from(SERVICE_CONTRACT)
                .join(CONTACT).on(CONTACT.ID.eq(SERVICE_CONTRACT.CONTACT_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(SERVICE_CONTRACT.PROPERTY_ID)).where(where));
        return PageResponse.of(ids.stream().map(byId::get).toList(), query, total);
    }

    private static Condition conditions(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.propertyId() != null) {
            conditions.add(SERVICE_CONTRACT.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.contactId() != null) {
            conditions.add(SERVICE_CONTRACT.CONTACT_ID.eq(filter.contactId()));
        }
        if (filter.trade() != null && !filter.trade().isBlank()) {
            conditions.add(SERVICE_CONTRACT.TRADE.eq(filter.trade().strip()));
        }
        if (filter.status() != null) {
            Condition ended = END_WITHOUT_NOTICE.isNotNull().and(END_WITHOUT_NOTICE.lt(filter.today()));
            conditions.add(switch (filter.status()) {
                case ENDED -> ended;
                case NOTICE_GIVEN -> DSL.not(ended).and(SERVICE_CONTRACT.NOTICE_DATE.isNotNull());
                case RUNNING -> DSL.not(ended).and(SERVICE_CONTRACT.NOTICE_DATE.isNull());
            });
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(SERVICE_CONTRACT.SUBJECT.likeIgnoreCase(pattern, '\\'),
                    CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, '\\'),
                    SERVICE_CONTRACT.CONTRACT_NUMBER.likeIgnoreCase(pattern, '\\'),
                    PROPERTY.NAME.likeIgnoreCase(pattern, '\\')));
        }
        return DSL.and(conditions);
    }

    /** All contracts, e.g. for the reminders. */
    List<Contract> all() {
        return fetch(DSL.noCondition());
    }

    Optional<Contract> find(long id) {
        return fetch(SERVICE_CONTRACT.ID.eq(id)).stream().findFirst();
    }

    private List<Contract> fetch(Condition condition) {
        List<Record> rows = dsl.select(SERVICE_CONTRACT.fields())
                .select(PROPERTY.NAME, CONTACT.DISPLAY_NAME, COST_TYPE.NAME)
                .from(SERVICE_CONTRACT)
                .join(PROPERTY).on(PROPERTY.ID.eq(SERVICE_CONTRACT.PROPERTY_ID))
                .join(CONTACT).on(CONTACT.ID.eq(SERVICE_CONTRACT.CONTACT_ID))
                .leftJoin(COST_TYPE).on(COST_TYPE.ID.eq(SERVICE_CONTRACT.COST_TYPE_ID))
                .where(condition).orderBy(SERVICE_CONTRACT.SUBJECT, SERVICE_CONTRACT.ID)
                .fetch().stream().toList();
        List<Long> ids = rows.stream().map(r -> r.get(SERVICE_CONTRACT.ID)).toList();
        Map<Long, List<ScopePlace>> scopes = new HashMap<>();
        dsl.select(SERVICE_CONTRACT_SCOPE.SERVICE_CONTRACT_ID, SERVICE_CONTRACT_SCOPE.BUILDING_ID,
                        SERVICE_CONTRACT_SCOPE.UNIT_ID, DSL.coalesce(UNIT.NAME, BUILDING.NAME))
                .from(SERVICE_CONTRACT_SCOPE)
                .leftJoin(BUILDING).on(BUILDING.ID.eq(SERVICE_CONTRACT_SCOPE.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(SERVICE_CONTRACT_SCOPE.UNIT_ID))
                .where(SERVICE_CONTRACT_SCOPE.SERVICE_CONTRACT_ID.in(ids))
                .orderBy(DSL.coalesce(UNIT.NAME, BUILDING.NAME))
                .forEach(r -> scopes.computeIfAbsent(r.value1(), k -> new ArrayList<>())
                        .add(new ScopePlace(r.value2(), r.value3(), r.value4())));
        Map<Long, List<Amount>> amounts = new HashMap<>();
        dsl.selectFrom(SERVICE_CONTRACT_AMOUNT).where(SERVICE_CONTRACT_AMOUNT.SERVICE_CONTRACT_ID.in(ids))
                .orderBy(SERVICE_CONTRACT_AMOUNT.VALID_FROM)
                .forEach(r -> amounts.computeIfAbsent(r.getServiceContractId(), k -> new ArrayList<>())
                        .add(new Amount(r.getId(), r.getValidFrom(), r.getAmount(),
                                AmountPeriod.valueOf(r.getPeriod()), r.getVersion())));
        return rows.stream().map(r -> {
            long id = r.get(SERVICE_CONTRACT.ID);
            return new Contract(id, data(r), r.get(PROPERTY.NAME), r.get(CONTACT.DISPLAY_NAME),
                    r.get(COST_TYPE.NAME), r.get(SERVICE_CONTRACT.NOTICE_DATE), scopes.getOrDefault(id, List.of()),
                    amounts.getOrDefault(id, List.of()), r.get(SERVICE_CONTRACT.VERSION));
        }).toList();
    }

    private static ContractData data(Record r) {
        String unit = r.get(SERVICE_CONTRACT.NOTICE_UNIT);
        return new ContractData(r.get(SERVICE_CONTRACT.PROPERTY_ID), r.get(SERVICE_CONTRACT.CONTACT_ID),
                r.get(SERVICE_CONTRACT.SUBJECT), r.get(SERVICE_CONTRACT.TRADE),
                r.get(SERVICE_CONTRACT.CONTRACT_NUMBER), r.get(SERVICE_CONTRACT.COST_TYPE_ID),
                r.get(SERVICE_CONTRACT.APPORTIONABLE), r.get(SERVICE_CONTRACT.START_DATE),
                r.get(SERVICE_CONTRACT.END_DATE), r.get(SERVICE_CONTRACT.MINIMUM_TERM_MONTHS),
                r.get(SERVICE_CONTRACT.RENEWAL_MONTHS), r.get(SERVICE_CONTRACT.NOTICE_AMOUNT),
                unit == null ? null : NoticeUnit.valueOf(unit), NoticeTo.valueOf(r.get(SERVICE_CONTRACT.NOTICE_TO)),
                r.get(SERVICE_CONTRACT.NOTES));
    }

    long insert(ContractData d) {
        return dsl.insertInto(SERVICE_CONTRACT).set(values(d)).returning(SERVICE_CONTRACT.ID)
                .fetchSingle(SERVICE_CONTRACT.ID);
    }

    boolean update(long id, int version, ContractData d) {
        return dsl.update(SERVICE_CONTRACT).set(values(d))
                .where(SERVICE_CONTRACT.ID.eq(id), SERVICE_CONTRACT.VERSION.eq(version)).execute() == 1;
    }

    boolean recordNotice(long id, int version, LocalDate noticeDate, LocalDate endDate) {
        return dsl.update(SERVICE_CONTRACT).set(SERVICE_CONTRACT.NOTICE_DATE, noticeDate)
                .set(SERVICE_CONTRACT.END_DATE, endDate)
                .where(SERVICE_CONTRACT.ID.eq(id), SERVICE_CONTRACT.VERSION.eq(version)).execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(SERVICE_CONTRACT)
                .where(SERVICE_CONTRACT.ID.eq(id), SERVICE_CONTRACT.VERSION.eq(version)).execute() == 1;
    }

    private static Map<Field<?>, Object> values(ContractData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(SERVICE_CONTRACT.PROPERTY_ID, d.propertyId());
        values.put(SERVICE_CONTRACT.CONTACT_ID, d.contactId());
        values.put(SERVICE_CONTRACT.SUBJECT, d.subject());
        values.put(SERVICE_CONTRACT.TRADE, d.trade());
        values.put(SERVICE_CONTRACT.CONTRACT_NUMBER, d.contractNumber());
        values.put(SERVICE_CONTRACT.COST_TYPE_ID, d.costTypeId());
        values.put(SERVICE_CONTRACT.APPORTIONABLE, d.apportionable());
        values.put(SERVICE_CONTRACT.START_DATE, d.startDate());
        values.put(SERVICE_CONTRACT.END_DATE, d.endDate());
        values.put(SERVICE_CONTRACT.MINIMUM_TERM_MONTHS, d.minimumTermMonths());
        values.put(SERVICE_CONTRACT.RENEWAL_MONTHS, d.renewalMonths());
        values.put(SERVICE_CONTRACT.NOTICE_AMOUNT, d.noticeAmount());
        values.put(SERVICE_CONTRACT.NOTICE_UNIT, d.noticeUnit() == null ? null : d.noticeUnit().name());
        values.put(SERVICE_CONTRACT.NOTICE_TO, d.noticeTo().name());
        values.put(SERVICE_CONTRACT.NOTES, d.notes());
        return values;
    }

    /** Replaces the buildings and units the contract is limited to. */
    void replaceScope(long contractId, List<Long> buildingIds, List<Long> unitIds) {
        dsl.deleteFrom(SERVICE_CONTRACT_SCOPE).where(SERVICE_CONTRACT_SCOPE.SERVICE_CONTRACT_ID.eq(contractId))
                .execute();
        for (Long buildingId : buildingIds) {
            dsl.insertInto(SERVICE_CONTRACT_SCOPE).set(SERVICE_CONTRACT_SCOPE.SERVICE_CONTRACT_ID, contractId)
                    .set(SERVICE_CONTRACT_SCOPE.BUILDING_ID, buildingId).execute();
        }
        for (Long unitId : unitIds) {
            dsl.insertInto(SERVICE_CONTRACT_SCOPE).set(SERVICE_CONTRACT_SCOPE.SERVICE_CONTRACT_ID, contractId)
                    .set(SERVICE_CONTRACT_SCOPE.UNIT_ID, unitId).execute();
        }
    }

    void insertAmount(long contractId, LocalDate validFrom, BigDecimal amount, AmountPeriod period) {
        dsl.insertInto(SERVICE_CONTRACT_AMOUNT).set(SERVICE_CONTRACT_AMOUNT.SERVICE_CONTRACT_ID, contractId)
                .set(SERVICE_CONTRACT_AMOUNT.VALID_FROM, validFrom).set(SERVICE_CONTRACT_AMOUNT.AMOUNT, amount)
                .set(SERVICE_CONTRACT_AMOUNT.PERIOD, period.name()).execute();
    }

    boolean deleteAmount(long contractId, long amountId, int version) {
        return dsl.deleteFrom(SERVICE_CONTRACT_AMOUNT).where(SERVICE_CONTRACT_AMOUNT.ID.eq(amountId),
                SERVICE_CONTRACT_AMOUNT.SERVICE_CONTRACT_ID.eq(contractId),
                SERVICE_CONTRACT_AMOUNT.VERSION.eq(version)).execute() == 1;
    }

    boolean hasBills(long contractId) {
        return dsl.fetchExists(BILL, BILL.SERVICE_CONTRACT_ID.eq(contractId));
    }

    List<ContractDocument> documents(long contractId) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.CATEGORY, DOCUMENT.VALID_UNTIL).from(DOCUMENT)
                .where(DOCUMENT.SERVICE_CONTRACT_ID.eq(contractId)).orderBy(DOCUMENT.CREATED_AT.desc())
                .fetch(r -> new ContractDocument(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** Links a document of the contract's property; false when it is not one. */
    boolean linkDocument(long contractId, long propertyId, long documentId) {
        return dsl.update(DOCUMENT).set(DOCUMENT.SERVICE_CONTRACT_ID, contractId)
                .where(DOCUMENT.ID.eq(documentId), DOCUMENT.PROPERTY_ID.eq(propertyId)).execute() == 1;
    }

    void unlinkDocument(long contractId, long documentId) {
        dsl.update(DOCUMENT).setNull(DOCUMENT.SERVICE_CONTRACT_ID)
                .where(DOCUMENT.ID.eq(documentId), DOCUMENT.SERVICE_CONTRACT_ID.eq(contractId)).execute();
    }

    boolean propertyExists(long propertyId) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(propertyId));
    }

    boolean isServiceProvider(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId), CONTACT.SERVICE_PROVIDER.isTrue());
    }

    boolean costTypeExists(long costTypeId) {
        return dsl.fetchExists(COST_TYPE, COST_TYPE.ID.eq(costTypeId));
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(dsl.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }
}
