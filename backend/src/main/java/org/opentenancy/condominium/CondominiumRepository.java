package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.BUDGET;
import static org.opentenancy.jooq.Tables.BUDGET_LINE;
import static org.opentenancy.jooq.Tables.BUDGET_UNIT_AMOUNT;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RESERVE;
import static org.opentenancy.jooq.Tables.SPECIAL_LEVY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.opentenancy.jooq.Tables.UNIT_ALLOCATION_VALUE;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.condominium.BudgetCalculator.Key;
import org.opentenancy.jooq.tables.records.BudgetRecord;
import org.opentenancy.jooq.tables.records.CommunityRecord;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Communities, reserves, budgets, unit accounts and special levies (requirement 029). Reads units, co-ownership
 * shares (unit allocation values, requirement 011) and ownerships of the property module. Requires the tenant.
 */
@Repository
class CondominiumRepository {

    /** Key of the advisory lock that serializes unit account references within an organization. */
    private static final int REFERENCE_LOCK = 29;

    enum VotingPrinciple {
        HEAD,
        UNIT,
        SHARE
    }

    enum BudgetStatus {
        DRAFT,
        ACTIVE,
        REPLACED
    }

    enum LineKind {
        COST,
        FEE,
        RESERVE
    }

    record Community(long id, long propertyId, String propertyName, String name, BigDecimal totalShares,
            VotingPrinciple votingPrinciple, LocalDate managementStart, LocalDate managementEnd,
            boolean saleConsentRequired, boolean propertyArchived, int version) {
    }

    record CommunityData(String name, BigDecimal totalShares, VotingPrinciple votingPrinciple,
            LocalDate managementStart, LocalDate managementEnd, boolean saleConsentRequired) {
    }

    record Reserve(long id, String name, BigDecimal openingBalance, LocalDate openingDate, int version) {
    }

    /** A unit of the community with its share, area and owners on a day (owner names are personal data). */
    record UnitRow(long id, String name, String type, BigDecimal share, BigDecimal area, List<String> owners) {

        @Override
        public String toString() {
            return "UnitRow[id=" + id + ", redacted]";
        }
    }

    record Budget(long id, long communityId, int year, BudgetStatus status, LocalDate activeFrom, boolean continues,
            LocalDate resolutionDate, String resolutionReference, int version) {
    }

    record BudgetLine(long id, LineKind kind, Long costTypeId, String costTypeName, Long reserveId,
            String reserveName, String description, BigDecimal amount, Key key) {
    }

    record LineData(LineKind kind, Long costTypeId, Long reserveId, String description, BigDecimal amount, Key key) {
    }

    record UnitAccount(long id, long communityId, long unitId, String unitName, String reference,
            LocalDate validFrom, LocalDate validTo, List<String> owners) {

        @Override
        public String toString() {
            return "UnitAccount[id=" + id + ", reference=" + reference + ", redacted]";
        }
    }

    record SpecialLevy(long id, String purpose, BigDecimal amount, Key key, Long reserveId, LocalDate dueDate,
            LocalDate resolutionDate, String resolutionReference) {
    }

    private final DSLContext dsl;

    CondominiumRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    // Community

    Optional<Community> communityOfProperty(long propertyId) {
        return selectCommunity().where(COMMUNITY.PROPERTY_ID.eq(propertyId)).fetchOptional(this::toCommunity);
    }

    Optional<Community> community(long id) {
        return selectCommunity().where(COMMUNITY.ID.eq(id)).fetchOptional(this::toCommunity);
    }

    List<Community> communities() {
        return selectCommunity().orderBy(COMMUNITY.NAME).fetch(this::toCommunity);
    }

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    long insertCommunity(long propertyId, CommunityData d) {
        return dsl.insertInto(COMMUNITY)
                .set(COMMUNITY.PROPERTY_ID, propertyId)
                .set(COMMUNITY.NAME, d.name())
                .set(COMMUNITY.TOTAL_SHARES, d.totalShares())
                .set(COMMUNITY.VOTING_PRINCIPLE, d.votingPrinciple().name())
                .set(COMMUNITY.MANAGEMENT_START, d.managementStart())
                .set(COMMUNITY.MANAGEMENT_END, d.managementEnd())
                .set(COMMUNITY.SALE_CONSENT_REQUIRED, d.saleConsentRequired())
                .returning(COMMUNITY.ID).fetchSingle(COMMUNITY.ID);
    }

    boolean updateCommunity(long id, int version, CommunityData d) {
        return dsl.update(COMMUNITY)
                .set(COMMUNITY.NAME, d.name())
                .set(COMMUNITY.TOTAL_SHARES, d.totalShares())
                .set(COMMUNITY.VOTING_PRINCIPLE, d.votingPrinciple().name())
                .set(COMMUNITY.MANAGEMENT_START, d.managementStart())
                .set(COMMUNITY.MANAGEMENT_END, d.managementEnd())
                .set(COMMUNITY.SALE_CONSENT_REQUIRED, d.saleConsentRequired())
                .where(COMMUNITY.ID.eq(id), COMMUNITY.VERSION.eq(version)).execute() == 1;
    }

    /** Units of the property (apartments, commercial, parking …) with share, area and owners on the day. */
    List<UnitRow> units(long propertyId, LocalDate day) {
        List<UnitRow> rows = new ArrayList<>();
        dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, UNIT.AREA_SQM).from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(UNIT.NAME, UNIT.ID)
                .forEach(r -> rows.add(new UnitRow(r.value1(), r.value2(), r.value3(), share(r.value1(), day),
                        r.value4(), owners(r.value1(), day, day))));
        return rows;
    }

    /** The co-ownership share (MEA) of the unit valid on the day, if any. */
    BigDecimal share(long unitId, LocalDate day) {
        return dsl.select(UNIT_ALLOCATION_VALUE.VALUE).from(UNIT_ALLOCATION_VALUE)
                .where(UNIT_ALLOCATION_VALUE.UNIT_ID.eq(unitId),
                        UNIT_ALLOCATION_VALUE.ALLOCATION_KEY.eq("CO_OWNERSHIP_SHARE"),
                        UNIT_ALLOCATION_VALUE.VALID_FROM.isNull().or(UNIT_ALLOCATION_VALUE.VALID_FROM.le(day)),
                        UNIT_ALLOCATION_VALUE.VALID_TO.isNull().or(UNIT_ALLOCATION_VALUE.VALID_TO.ge(day)))
                .orderBy(UNIT_ALLOCATION_VALUE.VALID_FROM.desc().nullsLast()).limit(1)
                .fetchOptional(UNIT_ALLOCATION_VALUE.VALUE).orElse(null);
    }

    /** Names of the owners of the unit in the period ("Last name, first name"). */
    List<String> owners(long unitId, LocalDate from, LocalDate to) {
        return dsl.selectDistinct(CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.UNIT_ID.eq(unitId),
                        OWNERSHIP.VALID_FROM.isNull().or(to == null ? DSL.trueCondition() : OWNERSHIP.VALID_FROM.le(to)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(from)))
                .orderBy(CONTACT.DISPLAY_NAME).fetch(CONTACT.DISPLAY_NAME);
    }

    /**
     * The names on a letter about the unit (requirement 215, L51): the owner marked as recipient of letters among the
     * ownerships of the period – if the mark changed within it, the one valid on {@code day}, else the latest –
     * otherwise every owner of the period.
     */
    List<String> letterNames(long unitId, LocalDate from, LocalDate to, LocalDate day) {
        var marked = dsl.select(CONTACT.DISPLAY_NAME, OWNERSHIP.VALID_FROM, OWNERSHIP.VALID_TO).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.UNIT_ID.eq(unitId), OWNERSHIP.LETTER_RECIPIENT.isTrue(),
                        OWNERSHIP.VALID_FROM.isNull().or(to == null ? DSL.trueCondition() : OWNERSHIP.VALID_FROM.le(to)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(from)))
                .orderBy(OWNERSHIP.VALID_FROM.desc().nullsLast(), OWNERSHIP.ID.desc()).fetch();
        if (marked.isEmpty()) {
            return owners(unitId, from, to);
        }
        return List.of(marked.stream()
                .filter(r -> (r.value2() == null || !r.value2().isAfter(day))
                        && (r.value3() == null || !r.value3().isBefore(day)))
                .findFirst().orElse(marked.getFirst()).value1());
    }

    /** The contacts owning the unit today, by name (the first one's language decides, requirement 057). */
    List<Long> ownerContactIds(long unitId, LocalDate day) {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.UNIT_ID.eq(unitId),
                        OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(day)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(day)))
                .orderBy(CONTACT.DISPLAY_NAME).fetch(CONTACT.ID);
    }

    // Reserves

    List<Reserve> reserves(long communityId) {
        return dsl.selectFrom(RESERVE).where(RESERVE.COMMUNITY_ID.eq(communityId)).orderBy(RESERVE.NAME)
                .fetch(r -> new Reserve(r.getId(), r.getName(), r.getOpeningBalance(), r.getOpeningDate(),
                        r.getVersion()));
    }

    long insertReserve(long communityId, String name, BigDecimal opening, LocalDate date) {
        return dsl.insertInto(RESERVE).set(RESERVE.COMMUNITY_ID, communityId).set(RESERVE.NAME, name)
                .set(RESERVE.OPENING_BALANCE, opening).set(RESERVE.OPENING_DATE, date)
                .returning(RESERVE.ID).fetchSingle(RESERVE.ID);
    }

    boolean reserveOf(long reserveId, long communityId) {
        return dsl.fetchExists(RESERVE, RESERVE.ID.eq(reserveId), RESERVE.COMMUNITY_ID.eq(communityId));
    }

    boolean costTypeExists(long costTypeId) {
        return dsl.fetchExists(COST_TYPE, COST_TYPE.ID.eq(costTypeId));
    }

    // Budgets

    List<Budget> budgets(long communityId) {
        return dsl.selectFrom(BUDGET).where(BUDGET.COMMUNITY_ID.eq(communityId)).orderBy(BUDGET.YEAR.desc())
                .fetch(CondominiumRepository::toBudget);
    }

    Optional<Budget> budget(long id) {
        return dsl.selectFrom(BUDGET).where(BUDGET.ID.eq(id)).fetchOptional(CondominiumRepository::toBudget);
    }

    /** Active and replaced budgets of all communities, for the house money. */
    List<Budget> chargeableBudgets() {
        return dsl.selectFrom(BUDGET).where(BUDGET.STATUS.in(BudgetStatus.ACTIVE.name(), BudgetStatus.REPLACED.name()))
                .orderBy(BUDGET.COMMUNITY_ID, BUDGET.ACTIVE_FROM).fetch(CondominiumRepository::toBudget);
    }

    long insertBudget(long communityId, int year) {
        return dsl.insertInto(BUDGET).set(BUDGET.COMMUNITY_ID, communityId).set(BUDGET.YEAR, year)
                .returning(BUDGET.ID).fetchSingle(BUDGET.ID);
    }

    boolean touchBudget(long id, int version) {
        return dsl.update(BUDGET).set(BUDGET.STATUS, BUDGET.STATUS)
                .where(BUDGET.ID.eq(id), BUDGET.VERSION.eq(version)).execute() == 1;
    }

    boolean deleteBudget(long id, int version) {
        return dsl.deleteFrom(BUDGET).where(BUDGET.ID.eq(id), BUDGET.VERSION.eq(version),
                BUDGET.STATUS.eq(BudgetStatus.DRAFT.name())).execute() == 1;
    }

    List<BudgetLine> lines(long budgetId) {
        return dsl.select(BUDGET_LINE.fields()).select(COST_TYPE.NAME, RESERVE.NAME).from(BUDGET_LINE)
                .leftJoin(COST_TYPE).on(COST_TYPE.ID.eq(BUDGET_LINE.COST_TYPE_ID))
                .leftJoin(RESERVE).on(RESERVE.ID.eq(BUDGET_LINE.RESERVE_ID))
                .where(BUDGET_LINE.BUDGET_ID.eq(budgetId)).orderBy(BUDGET_LINE.POSITION, BUDGET_LINE.ID)
                .fetch(r -> new BudgetLine(r.get(BUDGET_LINE.ID), LineKind.valueOf(r.get(BUDGET_LINE.KIND)),
                        r.get(BUDGET_LINE.COST_TYPE_ID), r.get(COST_TYPE.NAME), r.get(BUDGET_LINE.RESERVE_ID),
                        r.get(RESERVE.NAME), r.get(BUDGET_LINE.DESCRIPTION), r.get(BUDGET_LINE.AMOUNT),
                        Key.valueOf(r.get(BUDGET_LINE.ALLOCATION_KEY))));
    }

    void replaceLines(long budgetId, List<LineData> lines) {
        dsl.deleteFrom(BUDGET_LINE).where(BUDGET_LINE.BUDGET_ID.eq(budgetId)).execute();
        int position = 0;
        for (LineData l : lines) {
            dsl.insertInto(BUDGET_LINE).set(BUDGET_LINE.BUDGET_ID, budgetId).set(BUDGET_LINE.POSITION, position++)
                    .set(BUDGET_LINE.KIND, l.kind().name()).set(BUDGET_LINE.COST_TYPE_ID, l.costTypeId())
                    .set(BUDGET_LINE.RESERVE_ID, l.reserveId()).set(BUDGET_LINE.DESCRIPTION, l.description())
                    .set(BUDGET_LINE.AMOUNT, l.amount()).set(BUDGET_LINE.ALLOCATION_KEY, l.key().name())
                    .execute();
        }
    }

    boolean activate(long id, int version, LocalDate activeFrom, boolean continues, LocalDate resolutionDate,
            String resolutionReference, OffsetDateTime at) {
        return dsl.update(BUDGET).set(BUDGET.STATUS, BudgetStatus.ACTIVE.name()).set(BUDGET.ACTIVE_FROM, activeFrom)
                .set(BUDGET.CONTINUES, continues).set(BUDGET.RESOLUTION_DATE, resolutionDate)
                .set(BUDGET.RESOLUTION_REFERENCE, resolutionReference).set(BUDGET.ACTIVATED_AT, at)
                .where(BUDGET.ID.eq(id), BUDGET.VERSION.eq(version), BUDGET.STATUS.eq(BudgetStatus.DRAFT.name()))
                .execute() == 1;
    }

    /** Other active budgets of the community become replaced (they still apply to their earlier months). */
    void replaceOthers(long communityId, long budgetId) {
        dsl.update(BUDGET).set(BUDGET.STATUS, BudgetStatus.REPLACED.name())
                .where(BUDGET.COMMUNITY_ID.eq(communityId), BUDGET.ID.ne(budgetId),
                        BUDGET.STATUS.eq(BudgetStatus.ACTIVE.name()))
                .execute();
    }

    void storeUnitAmounts(long budgetId, List<BudgetCalculator.UnitAmount> amounts) {
        dsl.deleteFrom(BUDGET_UNIT_AMOUNT).where(BUDGET_UNIT_AMOUNT.BUDGET_ID.eq(budgetId)).execute();
        for (BudgetCalculator.UnitAmount a : amounts) {
            dsl.insertInto(BUDGET_UNIT_AMOUNT).set(BUDGET_UNIT_AMOUNT.BUDGET_ID, budgetId)
                    .set(BUDGET_UNIT_AMOUNT.UNIT_ID, a.unitId()).set(BUDGET_UNIT_AMOUNT.YEAR_TOTAL, a.yearTotal())
                    .set(BUDGET_UNIT_AMOUNT.MONTHLY, a.monthly()).execute();
        }
    }

    /** Monthly house money per unit of an activated budget. */
    Map<Long, BigDecimal> monthlyAmounts(long budgetId) {
        Map<Long, BigDecimal> amounts = new LinkedHashMap<>();
        dsl.select(BUDGET_UNIT_AMOUNT.UNIT_ID, BUDGET_UNIT_AMOUNT.MONTHLY).from(BUDGET_UNIT_AMOUNT)
                .where(BUDGET_UNIT_AMOUNT.BUDGET_ID.eq(budgetId))
                .forEach(r -> amounts.put(r.value1(), r.value2()));
        return amounts;
    }

    // Unit accounts

    List<UnitAccount> unitAccounts(long communityId) {
        return dsl.select(UNIT_ACCOUNT.fields()).select(UNIT.NAME).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                .where(UNIT_ACCOUNT.COMMUNITY_ID.eq(communityId))
                .orderBy(UNIT.NAME, UNIT_ACCOUNT.VALID_FROM)
                .fetch(r -> new UnitAccount(r.get(UNIT_ACCOUNT.ID), r.get(UNIT_ACCOUNT.COMMUNITY_ID),
                        r.get(UNIT_ACCOUNT.UNIT_ID), r.get(UNIT.NAME), r.get(UNIT_ACCOUNT.REFERENCE),
                        r.get(UNIT_ACCOUNT.VALID_FROM), r.get(UNIT_ACCOUNT.VALID_TO),
                        owners(r.get(UNIT_ACCOUNT.UNIT_ID), r.get(UNIT_ACCOUNT.VALID_FROM),
                                r.get(UNIT_ACCOUNT.VALID_TO))));
    }

    Optional<UnitAccount> unitAccount(long id) {
        return dsl.selectFrom(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(id)).fetchOptional()
                .flatMap(r -> unitAccounts(r.getCommunityId()).stream().filter(a -> a.id() == id).findFirst());
    }

    /** The account of the unit valid on the day. */
    Optional<Long> accountOn(long unitId, LocalDate day) {
        return dsl.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.UNIT_ID.eq(unitId), UNIT_ACCOUNT.VALID_FROM.le(day),
                        UNIT_ACCOUNT.VALID_TO.isNull().or(UNIT_ACCOUNT.VALID_TO.ge(day)))
                .fetchOptional(UNIT_ACCOUNT.ID);
    }

    /** The latest account of the unit. */
    Optional<UnitAccountRow> lastAccount(long unitId) {
        return dsl.selectFrom(UNIT_ACCOUNT).where(UNIT_ACCOUNT.UNIT_ID.eq(unitId))
                .orderBy(UNIT_ACCOUNT.VALID_FROM.desc()).limit(1)
                .fetchOptional(r -> new UnitAccountRow(r.getId(), r.getValidFrom(), r.getValidTo()));
    }

    record UnitAccountRow(long id, LocalDate validFrom, LocalDate validTo) {
    }

    long insertUnitAccount(long communityId, long unitId, LocalDate from) {
        dsl.select(DSL.field("pg_advisory_xact_lock({0}, current_tenant_id()::integer)", Object.class,
                DSL.inline(REFERENCE_LOCK))).fetch();
        int next = dsl.select(DSL.coalesce(DSL.max(DSL.cast(DSL.substring(UNIT_ACCOUNT.REFERENCE, 3), Integer.class)), 0))
                .from(UNIT_ACCOUNT).fetchSingle().value1() + 1;
        return dsl.insertInto(UNIT_ACCOUNT).set(UNIT_ACCOUNT.COMMUNITY_ID, communityId)
                .set(UNIT_ACCOUNT.UNIT_ID, unitId).set(UNIT_ACCOUNT.REFERENCE, "W-%06d".formatted(next))
                .set(UNIT_ACCOUNT.VALID_FROM, from).returning(UNIT_ACCOUNT.ID).fetchSingle(UNIT_ACCOUNT.ID);
    }

    void endUnitAccount(long id, LocalDate to) {
        dsl.update(UNIT_ACCOUNT).set(UNIT_ACCOUNT.VALID_TO, to).where(UNIT_ACCOUNT.ID.eq(id)).execute();
    }

    // Special levies

    List<SpecialLevy> specialLevies(long communityId) {
        return dsl.selectFrom(SPECIAL_LEVY).where(SPECIAL_LEVY.COMMUNITY_ID.eq(communityId))
                .orderBy(SPECIAL_LEVY.DUE_DATE.desc())
                .fetch(r -> new SpecialLevy(r.getId(), r.getPurpose(), r.getAmount(), Key.valueOf(r.getAllocationKey()),
                        r.getReserveId(), r.getDueDate(), r.getResolutionDate(), r.getResolutionReference()));
    }

    long insertSpecialLevy(long communityId, SpecialLevy l) {
        return dsl.insertInto(SPECIAL_LEVY).set(SPECIAL_LEVY.COMMUNITY_ID, communityId)
                .set(SPECIAL_LEVY.PURPOSE, l.purpose()).set(SPECIAL_LEVY.AMOUNT, l.amount())
                .set(SPECIAL_LEVY.ALLOCATION_KEY, l.key().name()).set(SPECIAL_LEVY.RESERVE_ID, l.reserveId())
                .set(SPECIAL_LEVY.DUE_DATE, l.dueDate()).set(SPECIAL_LEVY.RESOLUTION_DATE, l.resolutionDate())
                .set(SPECIAL_LEVY.RESOLUTION_REFERENCE, l.resolutionReference())
                .returning(SPECIAL_LEVY.ID).fetchSingle(SPECIAL_LEVY.ID);
    }

    private org.jooq.SelectOnConditionStep<org.jooq.Record> selectCommunity() {
        return dsl.select(COMMUNITY.fields()).select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT).from(COMMUNITY)
                .join(PROPERTY).on(PROPERTY.ID.eq(COMMUNITY.PROPERTY_ID));
    }

    private Community toCommunity(org.jooq.Record r) {
        CommunityRecord c = r.into(COMMUNITY);
        return new Community(c.getId(), c.getPropertyId(), r.get(PROPERTY.NAME), c.getName(), c.getTotalShares(),
                VotingPrinciple.valueOf(c.getVotingPrinciple()), c.getManagementStart(), c.getManagementEnd(),
                c.getSaleConsentRequired(), r.get(PROPERTY.ARCHIVED_AT) != null, c.getVersion());
    }

    private static Budget toBudget(BudgetRecord r) {
        return new Budget(r.getId(), r.getCommunityId(), r.getYear(), BudgetStatus.valueOf(r.getStatus()),
                r.getActiveFrom(), r.getContinues(), r.getResolutionDate(), r.getResolutionReference(),
                r.getVersion());
    }
}
