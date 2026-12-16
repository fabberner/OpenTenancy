package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.opentenancy.accounting.CostTypeRepository.AllocationValue;
import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.accounting.CostTypeRepository.Rule;
import org.opentenancy.property.MeterType;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Cost types, allocation rules of properties and allocation values of units (requirement 011). */
@Service
@Transactional
class CostTypeService {

    private final CostTypeRepository repository;

    CostTypeService(CostTypeRepository repository) {
        this.repository = repository;
    }

    /** The fields of a rule. */
    record RuleData(long costTypeId, AllocationKey key, UnitScope scope, String meterType, List<Long> unitIds,
            LocalDate validFrom, List<StatementCalculator.KeyPart> parts) {

        RuleData {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        RuleData(long costTypeId, AllocationKey key, UnitScope scope, String meterType, List<Long> unitIds,
                LocalDate validFrom) {
            this(costTypeId, key, scope, meterType, unitIds, validFrom, List.of());
        }
    }

    /** Keys a mixed key can combine (requirement 074): not DIRECT, HEATING_COSTS or MIXED itself. */
    static final Set<AllocationKey> PART_KEYS = EnumSet.of(AllocationKey.AREA, AllocationKey.PERSONS,
            AllocationKey.UNITS, AllocationKey.CO_OWNERSHIP_SHARE, AllocationKey.CONSUMPTION);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Only operating and heating costs can be passed on to tenants (decision 226). */
    private static void requireApportionableGroup(ExpenseGroup group, boolean apportionable) {
        if (apportionable && !group.apportionable()) {
            throw new FieldValidationException("apportionableByDefault", "NotApportionableGroup");
        }
    }

    @Transactional(readOnly = true)
    List<CostType> list() {
        return repository.findAll();
    }

    /** Own cost types get a generated code; the catalogue types keep theirs. */
    CostType create(String name, boolean apportionable, AllocationKey key, ExpenseGroup group,
            TaxCategory taxCategory) {
        requireSingleKey(key);
        String code = "CUSTOM_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        ExpenseGroup expenseGroup = group != null ? group
                : apportionable ? ExpenseGroup.OPERATING : ExpenseGroup.OTHER;
        requireApportionableGroup(expenseGroup, apportionable);
        return repository.find(repository.insert(code, name, apportionable, key, expenseGroup,
                taxCategory != null ? taxCategory : expenseGroup.defaultTaxCategory())).orElseThrow();
    }

    CostType update(long id, int version, String name, boolean apportionable, AllocationKey key, boolean active,
            ExpenseGroup group, TaxCategory taxCategory) {
        CostType current = repository.find(id).orElseThrow(CostTypeService::notFound);
        requireSingleKey(key);
        ExpenseGroup expenseGroup = group != null ? group : current.expenseGroup();
        requireApportionableGroup(expenseGroup, apportionable);
        if (!expenseGroup.apportionable() && current.expenseGroup().apportionable()
                && repository.hasApportionableBills(id)) {
            // Requirement 067: bills already passed on to tenants keep their cost type's group.
            throw new FieldValidationException("expenseGroup", "ApportionableBills");
        }
        TaxCategory category = taxCategory != null ? taxCategory
                : expenseGroup == current.expenseGroup() ? current.taxCategory() : expenseGroup.defaultTaxCategory();
        if (!repository.update(id, version, name, apportionable, key, active, expenseGroup, category)) {
            throw new ConcurrentModificationException();
        }
        return repository.find(id).orElseThrow();
    }

    /** A mixed key needs parts, so it is no default of a cost type. */
    private static void requireSingleKey(AllocationKey key) {
        if (key == AllocationKey.MIXED) {
            throw new FieldValidationException("defaultAllocationKey", "MixedOnlyInRules");
        }
    }

    @Transactional(readOnly = true)
    List<Rule> rules(long propertyId) {
        repository.propertyArchived(propertyId).orElseThrow(CostTypeService::notFound);
        return repository.rules(propertyId);
    }

    Rule createRule(long propertyId, RuleData data) {
        requireChangeable(propertyId);
        validate(propertyId, data);
        long id;
        try {
            id = repository.insertRule(propertyId, data.costTypeId(), data.key(), data.scope(), meterType(data),
                    data.validFrom());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        repository.replaceRuleUnits(id, unitIds(data));
        repository.replaceRuleParts(id, parts(data));
        return find(propertyId, id);
    }

    Rule updateRule(long propertyId, long ruleId, int version, RuleData data) {
        requireChangeable(propertyId);
        find(propertyId, ruleId);
        validate(propertyId, data);
        boolean updated;
        try {
            updated = repository.updateRule(propertyId, ruleId, version, data.costTypeId(), data.key(), data.scope(),
                    meterType(data), data.validFrom());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        repository.replaceRuleUnits(ruleId, unitIds(data));
        repository.replaceRuleParts(ruleId, parts(data));
        return find(propertyId, ruleId);
    }

    void deleteRule(long propertyId, long ruleId, int version) {
        requireChangeable(propertyId);
        find(propertyId, ruleId);
        if (!repository.deleteRule(propertyId, ruleId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    List<AllocationValue> values(long propertyId) {
        repository.propertyArchived(propertyId).orElseThrow(CostTypeService::notFound);
        return repository.values(propertyId);
    }

    AllocationValue createValue(long propertyId, long unitId, BigDecimal value, LocalDate from, LocalDate to) {
        requireChangeable(propertyId);
        requireUnit(propertyId, unitId);
        validatePeriod(from, to);
        long id = repository.insertValue(unitId, AllocationKey.CO_OWNERSHIP_SHARE, value, from, to);
        return value(propertyId, id);
    }

    AllocationValue updateValue(long propertyId, long id, int version, BigDecimal value, LocalDate from,
            LocalDate to) {
        requireChangeable(propertyId);
        value(propertyId, id);
        validatePeriod(from, to);
        if (!repository.updateValue(id, version, value, from, to)) {
            throw new ConcurrentModificationException();
        }
        return value(propertyId, id);
    }

    void deleteValue(long propertyId, long id, int version) {
        requireChangeable(propertyId);
        value(propertyId, id);
        if (!repository.deleteValue(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private void validate(long propertyId, RuleData data) {
        CostType type = repository.find(data.costTypeId())
                .orElseThrow(() -> new FieldValidationException("costTypeId", "CostTypeExists"));
        if (!type.active()) {
            throw new FieldValidationException("costTypeId", "CostTypeInactive");
        }
        if (data.key() == AllocationKey.CONSUMPTION) {
            requireMeterType("meterType", data.meterType());
        }
        if (data.key() == AllocationKey.MIXED) {
            validateParts(data.parts());
        }
        if (data.scope() == UnitScope.SELECTED) {
            if (data.unitIds() == null || data.unitIds().isEmpty()) {
                throw new FieldValidationException("unitIds", "NotEmpty");
            }
            if (!repository.unitsOfProperty(propertyId, new LinkedHashSet<>(data.unitIds()))) {
                throw new FieldValidationException("unitIds", "UnitOfProperty");
            }
        }
    }

    private static void requireMeterType(String field, String meterType) {
        if (meterType == null || meterType.isBlank()) {
            throw new FieldValidationException(field, "NotBlank");
        }
        if (Arrays.stream(MeterType.values()).noneMatch(t -> t.name().equals(meterType))) {
            throw new FieldValidationException(field, "Pattern");
        }
    }

    /** Two or three parts of allowed keys, each key once (consumption once per meter type), adding up to 100 %. */
    private static void validateParts(List<StatementCalculator.KeyPart> parts) {
        if (parts.size() < 2 || parts.size() > 3) {
            throw new FieldValidationException("parts", "MixedPartCount");
        }
        Set<String> seen = new java.util.HashSet<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < parts.size(); i++) {
            StatementCalculator.KeyPart part = parts.get(i);
            if (part.key() == null || !PART_KEYS.contains(part.key())) {
                throw new FieldValidationException("parts[" + i + "].allocationKey", "MixedPartKey");
            }
            if (part.key() == AllocationKey.CONSUMPTION) {
                requireMeterType("parts[" + i + "].meterType", part.meterType());
            }
            if (!seen.add(part.key() + "/" + (part.key() == AllocationKey.CONSUMPTION ? part.meterType() : ""))) {
                throw new FieldValidationException("parts[" + i + "].allocationKey", "MixedPartDuplicate");
            }
            if (part.percent() == null || part.percent().signum() <= 0 || part.percent().compareTo(HUNDRED) >= 0) {
                throw new FieldValidationException("parts[" + i + "].percent", "MixedPartPercent");
            }
            sum = sum.add(part.percent());
        }
        if (sum.compareTo(HUNDRED) != 0) {
            throw new FieldValidationException("parts", "MixedPartSum");
        }
    }

    private static List<StatementCalculator.KeyPart> parts(RuleData data) {
        return data.key() != AllocationKey.MIXED ? List.of() : data.parts().stream()
                .map(p -> new StatementCalculator.KeyPart(p.key(),
                        p.key() == AllocationKey.CONSUMPTION ? p.meterType() : null, p.percent()))
                .toList();
    }

    private static String meterType(RuleData data) {
        return data.key() == AllocationKey.CONSUMPTION ? data.meterType() : null;
    }

    private static List<Long> unitIds(RuleData data) {
        return data.scope() == UnitScope.SELECTED ? List.copyOf(new LinkedHashSet<>(data.unitIds())) : List.of();
    }

    private Rule find(long propertyId, long ruleId) {
        return repository.rules(propertyId).stream().filter(r -> r.id() == ruleId).findFirst()
                .orElseThrow(CostTypeService::notFound);
    }

    private AllocationValue value(long propertyId, long id) {
        return repository.values(propertyId).stream().filter(v -> v.id() == id).findFirst()
                .orElseThrow(CostTypeService::notFound);
    }

    private void requireUnit(long propertyId, long unitId) {
        if (repository.propertyOfUnit(unitId).filter(p -> p == propertyId).isEmpty()) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
    }

    private void requireChangeable(long propertyId) {
        if (repository.propertyArchived(propertyId).orElseThrow(CostTypeService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
    }

    private static void validatePeriod(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new FieldValidationException("validTo", "ValidPeriod");
        }
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
