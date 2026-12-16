package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.STATEMENT_POSITION;
import static org.opentenancy.jooq.Tables.STATEMENT_POSITION_COST_TYPE;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/**
 * Statement positions (requirement 074): the organization's default ({@code property_id} null) or the own positions
 * of a property. Requires the tenant to be bound.
 */
@Repository
class StatementPositionRepository {

    /** A position with its names and cost types, in their order. */
    record Position(String nameDe, String nameEn, List<Long> costTypeIds) {

        Position {
            costTypeIds = List.copyOf(costTypeIds);
        }
    }

    private final DSLContext dsl;

    StatementPositionRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The stored positions in their order; empty if none are stored. */
    List<Position> positions(Long propertyId) {
        record Row(String nameDe, String nameEn, List<Long> costTypeIds) {
        }
        Map<Long, Row> rows = new LinkedHashMap<>();
        dsl.selectFrom(STATEMENT_POSITION).where(of(propertyId))
                .orderBy(STATEMENT_POSITION.SORT_ORDER, STATEMENT_POSITION.ID)
                .forEach(r -> rows.put(r.getId(), new Row(r.getNameDe(), r.getNameEn(), new ArrayList<>())));
        if (rows.isEmpty()) {
            return List.of();
        }
        dsl.select(STATEMENT_POSITION_COST_TYPE.POSITION_ID, STATEMENT_POSITION_COST_TYPE.COST_TYPE_ID)
                .from(STATEMENT_POSITION_COST_TYPE)
                .where(STATEMENT_POSITION_COST_TYPE.POSITION_ID.in(rows.keySet()))
                .orderBy(STATEMENT_POSITION_COST_TYPE.ID)
                .forEach(r -> rows.get(r.value1()).costTypeIds().add(r.value2()));
        return rows.values().stream().map(r -> new Position(r.nameDe(), r.nameEn(), r.costTypeIds())).toList();
    }

    boolean exists(Long propertyId) {
        return dsl.fetchExists(STATEMENT_POSITION, of(propertyId));
    }

    /** Replaces the stored positions by the given ones. */
    void replace(Long propertyId, List<Position> positions) {
        delete(propertyId);
        for (int i = 0; i < positions.size(); i++) {
            Position p = positions.get(i);
            long id = dsl.insertInto(STATEMENT_POSITION)
                    .set(STATEMENT_POSITION.PROPERTY_ID, propertyId)
                    .set(STATEMENT_POSITION.SORT_ORDER, i)
                    .set(STATEMENT_POSITION.NAME_DE, p.nameDe())
                    .set(STATEMENT_POSITION.NAME_EN, p.nameEn())
                    .returning(STATEMENT_POSITION.ID).fetchSingle(STATEMENT_POSITION.ID);
            for (long costTypeId : p.costTypeIds()) {
                dsl.insertInto(STATEMENT_POSITION_COST_TYPE)
                        .set(STATEMENT_POSITION_COST_TYPE.POSITION_ID, id)
                        .set(STATEMENT_POSITION_COST_TYPE.COST_TYPE_ID, costTypeId)
                        .execute();
            }
        }
    }

    void delete(Long propertyId) {
        dsl.deleteFrom(STATEMENT_POSITION).where(of(propertyId)).execute();
    }

    private static Condition of(Long propertyId) {
        return propertyId == null ? STATEMENT_POSITION.PROPERTY_ID.isNull()
                : STATEMENT_POSITION.PROPERTY_ID.eq(propertyId);
    }
}
