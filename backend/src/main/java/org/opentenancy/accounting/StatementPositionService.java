package org.opentenancy.accounting;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.accounting.CostTypeRepository.Rule;
import org.opentenancy.accounting.StatementPositionRepository.Position;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Statement positions (requirement 074, decision 242): which cost types form a position of the utility statement, its
 * names and its order. A property uses its own positions or the organization's default; without a stored default the
 * preset applies: one position per cost type in catalogue order, water supply and sewage together. Cost types in no
 * position are added at the end as positions of their own. Positions change only how statements are shown, not the
 * amounts.
 */
@Service
@Transactional
public class StatementPositionService {

    static final String WATER_SUPPLY = "BETRKV_02_WATER_SUPPLY";
    static final String SEWAGE = "BETRKV_03_SEWAGE";

    /** A position as shown: {@code consistent} if all its cost types use the same key and units. */
    record ShownPosition(String nameDe, String nameEn, List<Long> costTypeIds, boolean consistent) {
    }

    /** The positions of a property or the default; {@code own}: the property's own positions. */
    record Positions(boolean own, boolean defaultStored, List<ShownPosition> positions) {
    }

    /** Where a cost type's lines go in a statement: the position's names and its place. */
    public record Placement(String nameDe, String nameEn, int order) {
    }

    private final StatementPositionRepository repository;
    private final CostTypeRepository costTypes;
    private final Clock clock;

    StatementPositionService(StatementPositionRepository repository, CostTypeRepository costTypes, Clock clock) {
        this.repository = repository;
        this.costTypes = costTypes;
        this.clock = clock;
    }

    /** The organization's default: consistent when the cost types' default keys agree. */
    @Transactional(readOnly = true)
    Positions defaults() {
        List<CostType> types = costTypes.findAll();
        List<Position> positions = complete(stored(null, types), types, false);
        Map<Long, CostType> byId = byId(types);
        return new Positions(false, repository.exists(null), positions.stream()
                .map(p -> shown(p, id -> byId.get(id).defaultKey().name())).toList());
    }

    /** The positions of a property, with the rule check (same key and units in a position). */
    @Transactional(readOnly = true)
    Positions property(long propertyId) {
        requireProperty(propertyId);
        List<CostType> types = costTypes.findAll();
        boolean own = repository.exists(propertyId);
        List<Position> positions = complete(own ? stored(propertyId, types) : stored(null, types), types, false);
        Map<Long, String> keys = ruleKeys(propertyId, types);
        return new Positions(own, repository.exists(null),
                positions.stream().map(p -> shown(p, keys::get)).toList());
    }

    Positions saveDefaults(List<Position> positions) {
        repository.replace(null, validated(positions));
        return defaults();
    }

    /** Back to the preset. */
    Positions resetDefaults() {
        repository.delete(null);
        return defaults();
    }

    Positions saveOwn(long propertyId, List<Position> positions) {
        requireChangeable(propertyId);
        repository.replace(propertyId, validated(positions));
        return property(propertyId);
    }

    /** The property uses the default again. */
    Positions useDefault(long propertyId) {
        requireChangeable(propertyId);
        repository.delete(propertyId);
        return property(propertyId);
    }

    /**
     * The position of every cost type (also inactive ones) for the statements of a property, stored with their lines
     * as a snapshot.
     */
    @Transactional(readOnly = true)
    public Map<Long, Placement> placements(long propertyId) {
        List<CostType> types = costTypes.findAll();
        return placementsOf(complete(repository.exists(propertyId) ? stored(propertyId, types)
                : stored(null, types), types, true));
    }

    /** The position of every cost type by the organization's default (reports over several properties). */
    @Transactional(readOnly = true)
    public Map<Long, Placement> defaultPlacements() {
        List<CostType> types = costTypes.findAll();
        return placementsOf(complete(stored(null, types), types, true));
    }

    private static Map<Long, Placement> placementsOf(List<Position> positions) {
        Map<Long, Placement> placements = new HashMap<>();
        for (int i = 0; i < positions.size(); i++) {
            Position p = positions.get(i);
            for (long id : p.costTypeIds()) {
                placements.put(id, new Placement(p.nameDe(), p.nameEn(), i));
            }
        }
        return placements;
    }

    /** The stored positions, or the preset if there are none (only for the default). */
    private List<Position> stored(Long propertyId, List<CostType> types) {
        List<Position> stored = repository.positions(propertyId);
        return stored.isEmpty() && propertyId == null ? preset(types) : stored;
    }

    /** One position per cost type in catalogue order; water supply and sewage as "Wasser und Abwasser". */
    static List<Position> preset(List<CostType> types) {
        List<CostType> sorted = types.stream().sorted(Comparator.comparingInt(CostType::sortOrder)
                .thenComparing(CostType::name).thenComparingLong(CostType::id)).toList();
        CostType water = sorted.stream().filter(c -> WATER_SUPPLY.equals(c.code())).findFirst().orElse(null);
        CostType sewage = sorted.stream().filter(c -> SEWAGE.equals(c.code())).findFirst().orElse(null);
        List<Position> positions = new ArrayList<>();
        for (CostType type : sorted) {
            if (water != null && sewage != null && type == sewage) {
                continue;
            }
            if (water != null && sewage != null && type == water) {
                positions.add(new Position("Wasser und Abwasser", "Water and sewage",
                        List.of(water.id(), sewage.id())));
            } else {
                positions.add(new Position(type.name(), type.name(), List.of(type.id())));
            }
        }
        return positions;
    }

    /**
     * Without unknown cost types and empty positions; cost types in no position are added at the end in catalogue
     * order. Unless {@code all} (for statements and reports), only active cost types that can be passed on to tenants
     * (operating and heating costs, requirement 067) are shown.
     */
    static List<Position> complete(List<Position> positions, List<CostType> types, boolean all) {
        Map<Long, CostType> byId = byId(types);
        Set<Long> placed = new HashSet<>();
        List<Position> result = new ArrayList<>();
        for (Position p : positions) {
            List<Long> ids = p.costTypeIds().stream().filter(byId::containsKey).filter(placed::add)
                    .filter(id -> all || shown(byId.get(id))).toList();
            if (!ids.isEmpty()) {
                result.add(new Position(p.nameDe(), p.nameEn(), ids));
            }
        }
        types.stream().filter(c -> !placed.contains(c.id())).filter(c -> all || shown(c))
                .sorted(Comparator.comparingInt(CostType::sortOrder).thenComparing(CostType::name))
                .forEach(c -> result.add(new Position(c.name(), c.name(), List.of(c.id()))));
        return result;
    }

    private static boolean shown(CostType type) {
        return type.active() && type.expenseGroup().apportionable();
    }

    private static ShownPosition shown(Position p, java.util.function.Function<Long, String> key) {
        boolean consistent = p.costTypeIds().stream().map(key).distinct().count() <= 1;
        return new ShownPosition(p.nameDe(), p.nameEn(), p.costTypeIds(), consistent);
    }

    /**
     * Per cost type what makes its distribution: key, meter type, parts, scope and units of the rule valid today, or
     * the cost type's default key for all units.
     */
    private Map<Long, String> ruleKeys(long propertyId, List<CostType> types) {
        LocalDate today = LocalDate.now(clock);
        Map<Long, Rule> rules = new LinkedHashMap<>();
        costTypes.rules(propertyId).stream().filter(r -> !r.validFrom().isAfter(today))
                .forEach(r -> rules.merge(r.costTypeId(), r, (a, b) -> a.validFrom().isAfter(b.validFrom()) ? a : b));
        Map<Long, String> keys = new HashMap<>();
        for (CostType type : types) {
            Rule rule = rules.get(type.id());
            keys.put(type.id(), rule == null ? type.defaultKey().name() + "|ALL"
                    : rule.key().name() + "|" + Objects.toString(rule.meterType(), "") + "|" + rule.parts() + "|"
                            + rule.scope().name() + "|" + rule.unitIds().stream().sorted().toList());
        }
        return keys;
    }

    /** Names required, each cost type in at most one position. */
    private List<Position> validated(List<Position> positions) {
        Set<Long> known = new HashSet<>(costTypes.findAll().stream().map(CostType::id).toList());
        Set<Long> seen = new HashSet<>();
        List<Position> result = new ArrayList<>();
        for (int i = 0; i < positions.size(); i++) {
            Position p = positions.get(i);
            if (p.nameDe() == null || p.nameDe().isBlank()) {
                throw new FieldValidationException("positions[" + i + "].nameDe", "NotBlank");
            }
            if (p.nameEn() == null || p.nameEn().isBlank()) {
                throw new FieldValidationException("positions[" + i + "].nameEn", "NotBlank");
            }
            for (long id : p.costTypeIds()) {
                if (!known.contains(id)) {
                    throw new FieldValidationException("positions[" + i + "].costTypeIds", "CostTypeExists");
                }
                if (!seen.add(id)) {
                    throw new FieldValidationException("positions[" + i + "].costTypeIds", "CostTypeInOnePosition");
                }
            }
            result.add(new Position(p.nameDe().strip(), p.nameEn().strip(), p.costTypeIds()));
        }
        return result;
    }

    private static Map<Long, CostType> byId(List<CostType> types) {
        Map<Long, CostType> byId = new HashMap<>();
        types.forEach(c -> byId.put(c.id(), c));
        return byId;
    }

    private void requireProperty(long propertyId) {
        costTypes.propertyArchived(propertyId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void requireChangeable(long propertyId) {
        if (costTypes.propertyArchived(propertyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
    }
}
