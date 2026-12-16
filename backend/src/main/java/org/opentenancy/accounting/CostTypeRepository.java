package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.COST_ALLOCATION_RULE;
import static org.opentenancy.jooq.Tables.COST_ALLOCATION_RULE_PART;
import static org.opentenancy.jooq.Tables.COST_ALLOCATION_RULE_UNIT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ALLOCATION_VALUE;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Cost types, allocation rules and allocation values (requirement 011). Requires the tenant to be bound (row-level
 * security); audit fields and version: ADR-013.
 */
@Repository
class CostTypeRepository {

    private final DSLContext dsl;

    CostTypeRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record CostType(long id, String code, String name, boolean apportionableByDefault, AllocationKey defaultKey,
            boolean active, int sortOrder, ExpenseGroup expenseGroup, TaxCategory taxCategory, int version) {
    }

    record Rule(long id, long propertyId, long costTypeId, AllocationKey key, UnitScope scope, String meterType,
            List<Long> unitIds, LocalDate validFrom, int version, List<StatementCalculator.KeyPart> parts) {

        Rule {
            unitIds = List.copyOf(unitIds);
            parts = List.copyOf(parts);
        }
    }

    record AllocationValue(long id, long unitId, AllocationKey key, BigDecimal value, LocalDate validFrom,
            LocalDate validTo, int version) {
    }

    // Cost types

    List<CostType> findAll() {
        return dsl.selectFrom(COST_TYPE).orderBy(COST_TYPE.SORT_ORDER, DSL.lower(COST_TYPE.NAME), COST_TYPE.ID)
                .fetch(r -> new CostType(r.getId(), r.getCode(), r.getName(), r.getApportionableByDefault(),
                        AllocationKey.valueOf(r.getDefaultAllocationKey()), r.getActive(), r.getSortOrder(),
                        ExpenseGroup.valueOf(r.getExpenseGroup()), TaxCategory.valueOf(r.getTaxCategory()),
                        r.getVersion()));
    }

    /** The property of an allocation rule (undo from the history, requirement 132); empty if it is gone. */
    Optional<Long> propertyOfRule(long ruleId) {
        return dsl.select(COST_ALLOCATION_RULE.PROPERTY_ID).from(COST_ALLOCATION_RULE)
                .where(COST_ALLOCATION_RULE.ID.eq(ruleId)).fetchOptional(COST_ALLOCATION_RULE.PROPERTY_ID);
    }

    Optional<CostType> find(long id) {
        return findAll().stream().filter(c -> c.id() == id).findFirst();
    }

    long insert(String code, String name, boolean apportionable, AllocationKey key, ExpenseGroup group,
            TaxCategory taxCategory) {
        return dsl.insertInto(COST_TYPE)
                .set(COST_TYPE.CODE, code)
                .set(COST_TYPE.NAME, name)
                .set(COST_TYPE.APPORTIONABLE_BY_DEFAULT, apportionable)
                .set(COST_TYPE.DEFAULT_ALLOCATION_KEY, key.name())
                .set(COST_TYPE.EXPENSE_GROUP, group.name())
                .set(COST_TYPE.TAX_CATEGORY, taxCategory.name())
                .returning(COST_TYPE.ID).fetchSingle(COST_TYPE.ID);
    }

    boolean update(long id, int expectedVersion, String name, boolean apportionable, AllocationKey key,
            boolean active, ExpenseGroup group, TaxCategory taxCategory) {
        return dsl.update(COST_TYPE)
                .set(COST_TYPE.NAME, name)
                .set(COST_TYPE.APPORTIONABLE_BY_DEFAULT, apportionable)
                .set(COST_TYPE.DEFAULT_ALLOCATION_KEY, key.name())
                .set(COST_TYPE.EXPENSE_GROUP, group.name())
                .set(COST_TYPE.TAX_CATEGORY, taxCategory.name())
                .set(COST_TYPE.ACTIVE, active)
                .where(COST_TYPE.ID.eq(id), COST_TYPE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Whether a bill of the cost type has an apportionable amount (requirement 067). */
    boolean hasApportionableBills(long costTypeId) {
        return dsl.fetchExists(BILL, BILL.COST_TYPE_ID.eq(costTypeId), BILL.APPORTIONABLE_AMOUNT.gt(BigDecimal.ZERO));
    }

    // Rules

    List<Rule> rules(long propertyId) {
        Map<Long, List<Long>> units = new HashMap<>();
        dsl.select(COST_ALLOCATION_RULE_UNIT.RULE_ID, COST_ALLOCATION_RULE_UNIT.UNIT_ID)
                .from(COST_ALLOCATION_RULE_UNIT).join(COST_ALLOCATION_RULE)
                .on(COST_ALLOCATION_RULE.ID.eq(COST_ALLOCATION_RULE_UNIT.RULE_ID))
                .where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId))
                .orderBy(COST_ALLOCATION_RULE_UNIT.UNIT_ID)
                .forEach(r -> units.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        Map<Long, List<StatementCalculator.KeyPart>> parts = new HashMap<>();
        dsl.select(COST_ALLOCATION_RULE_PART.fields()).from(COST_ALLOCATION_RULE_PART).join(COST_ALLOCATION_RULE)
                .on(COST_ALLOCATION_RULE.ID.eq(COST_ALLOCATION_RULE_PART.RULE_ID))
                .where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId))
                .orderBy(COST_ALLOCATION_RULE_PART.SORT_ORDER, COST_ALLOCATION_RULE_PART.ID)
                .forEach(r -> parts.computeIfAbsent(r.get(COST_ALLOCATION_RULE_PART.RULE_ID), k -> new ArrayList<>())
                        .add(new StatementCalculator.KeyPart(
                                AllocationKey.valueOf(r.get(COST_ALLOCATION_RULE_PART.ALLOCATION_KEY)),
                                r.get(COST_ALLOCATION_RULE_PART.METER_TYPE), r.get(COST_ALLOCATION_RULE_PART.PERCENT))));
        return dsl.selectFrom(COST_ALLOCATION_RULE).where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId))
                .orderBy(COST_ALLOCATION_RULE.COST_TYPE_ID, COST_ALLOCATION_RULE.VALID_FROM)
                .fetch(r -> new Rule(r.getId(), r.getPropertyId(), r.getCostTypeId(),
                        AllocationKey.valueOf(r.getAllocationKey()), UnitScope.valueOf(r.getUnitScope()),
                        r.getMeterType(), units.getOrDefault(r.getId(), List.of()), r.getValidFrom(),
                        r.getVersion(), parts.getOrDefault(r.getId(), List.of())));
    }

    long insertRule(long propertyId, long costTypeId, AllocationKey key, UnitScope scope, String meterType,
            LocalDate validFrom) {
        return dsl.insertInto(COST_ALLOCATION_RULE)
                .set(COST_ALLOCATION_RULE.PROPERTY_ID, propertyId)
                .set(COST_ALLOCATION_RULE.COST_TYPE_ID, costTypeId)
                .set(COST_ALLOCATION_RULE.ALLOCATION_KEY, key.name())
                .set(COST_ALLOCATION_RULE.UNIT_SCOPE, scope.name())
                .set(COST_ALLOCATION_RULE.METER_TYPE, meterType)
                .set(COST_ALLOCATION_RULE.VALID_FROM, validFrom)
                .returning(COST_ALLOCATION_RULE.ID).fetchSingle(COST_ALLOCATION_RULE.ID);
    }

    boolean updateRule(long propertyId, long ruleId, int expectedVersion, long costTypeId, AllocationKey key,
            UnitScope scope, String meterType, LocalDate validFrom) {
        return dsl.update(COST_ALLOCATION_RULE)
                .set(COST_ALLOCATION_RULE.COST_TYPE_ID, costTypeId)
                .set(COST_ALLOCATION_RULE.ALLOCATION_KEY, key.name())
                .set(COST_ALLOCATION_RULE.UNIT_SCOPE, scope.name())
                .set(COST_ALLOCATION_RULE.METER_TYPE, meterType)
                .set(COST_ALLOCATION_RULE.VALID_FROM, validFrom)
                .where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId), COST_ALLOCATION_RULE.ID.eq(ruleId),
                        COST_ALLOCATION_RULE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    void replaceRuleUnits(long ruleId, Collection<Long> unitIds) {
        dsl.deleteFrom(COST_ALLOCATION_RULE_UNIT).where(COST_ALLOCATION_RULE_UNIT.RULE_ID.eq(ruleId)).execute();
        for (long unitId : unitIds) {
            dsl.insertInto(COST_ALLOCATION_RULE_UNIT).set(COST_ALLOCATION_RULE_UNIT.RULE_ID, ruleId)
                    .set(COST_ALLOCATION_RULE_UNIT.UNIT_ID, unitId).execute();
        }
    }

    /** The parts of a mixed key, in their order (requirement 074). */
    void replaceRuleParts(long ruleId, List<StatementCalculator.KeyPart> parts) {
        dsl.deleteFrom(COST_ALLOCATION_RULE_PART).where(COST_ALLOCATION_RULE_PART.RULE_ID.eq(ruleId)).execute();
        for (int i = 0; i < parts.size(); i++) {
            StatementCalculator.KeyPart part = parts.get(i);
            dsl.insertInto(COST_ALLOCATION_RULE_PART).set(COST_ALLOCATION_RULE_PART.RULE_ID, ruleId)
                    .set(COST_ALLOCATION_RULE_PART.SORT_ORDER, i)
                    .set(COST_ALLOCATION_RULE_PART.ALLOCATION_KEY, part.key().name())
                    .set(COST_ALLOCATION_RULE_PART.METER_TYPE, part.meterType())
                    .set(COST_ALLOCATION_RULE_PART.PERCENT, part.percent()).execute();
        }
    }

    boolean deleteRule(long propertyId, long ruleId, int expectedVersion) {
        return dsl.deleteFrom(COST_ALLOCATION_RULE)
                .where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId), COST_ALLOCATION_RULE.ID.eq(ruleId),
                        COST_ALLOCATION_RULE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    // Allocation values

    List<AllocationValue> values(long propertyId) {
        return dsl.select(UNIT_ALLOCATION_VALUE.fields()).from(UNIT_ALLOCATION_VALUE)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ALLOCATION_VALUE.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(DSL.lower(UNIT.NAME), UNIT_ALLOCATION_VALUE.VALID_FROM)
                .fetch(r -> new AllocationValue(r.get(UNIT_ALLOCATION_VALUE.ID), r.get(UNIT_ALLOCATION_VALUE.UNIT_ID),
                        AllocationKey.valueOf(r.get(UNIT_ALLOCATION_VALUE.ALLOCATION_KEY)),
                        r.get(UNIT_ALLOCATION_VALUE.VALUE), r.get(UNIT_ALLOCATION_VALUE.VALID_FROM),
                        r.get(UNIT_ALLOCATION_VALUE.VALID_TO), r.get(UNIT_ALLOCATION_VALUE.VERSION)));
    }

    long insertValue(long unitId, AllocationKey key, BigDecimal value, LocalDate validFrom, LocalDate validTo) {
        return dsl.insertInto(UNIT_ALLOCATION_VALUE)
                .set(UNIT_ALLOCATION_VALUE.UNIT_ID, unitId)
                .set(UNIT_ALLOCATION_VALUE.ALLOCATION_KEY, key.name())
                .set(UNIT_ALLOCATION_VALUE.VALUE, value)
                .set(UNIT_ALLOCATION_VALUE.VALID_FROM, validFrom)
                .set(UNIT_ALLOCATION_VALUE.VALID_TO, validTo)
                .returning(UNIT_ALLOCATION_VALUE.ID).fetchSingle(UNIT_ALLOCATION_VALUE.ID);
    }

    boolean updateValue(long id, int expectedVersion, BigDecimal value, LocalDate validFrom, LocalDate validTo) {
        return dsl.update(UNIT_ALLOCATION_VALUE)
                .set(UNIT_ALLOCATION_VALUE.VALUE, value)
                .set(UNIT_ALLOCATION_VALUE.VALID_FROM, validFrom)
                .set(UNIT_ALLOCATION_VALUE.VALID_TO, validTo)
                .where(UNIT_ALLOCATION_VALUE.ID.eq(id), UNIT_ALLOCATION_VALUE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean deleteValue(long id, int expectedVersion) {
        return dsl.deleteFrom(UNIT_ALLOCATION_VALUE)
                .where(UNIT_ALLOCATION_VALUE.ID.eq(id), UNIT_ALLOCATION_VALUE.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    // Checks

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    /** The property of a unit, if the unit exists in this organization. */
    Optional<Long> propertyOfUnit(long unitId) {
        return dsl.select(BUILDING.PROPERTY_ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId)).fetchOptional(Record1::value1);
    }

    boolean unitsOfProperty(long propertyId, Collection<Long> unitIds) {
        return dsl.fetchCount(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.in(unitIds), BUILDING.PROPERTY_ID.eq(propertyId))) == unitIds.size();
    }
}
