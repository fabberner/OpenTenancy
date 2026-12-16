package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. Reads the owner's
 * display name from the contacts module's table; the composite foreign keys keep everything in one organization.
 */
@Repository
class OwnershipRepository {

    private final DSLContext dsl;

    OwnershipRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<Ownership> findByProperty(long propertyId) {
        return select().where(OWNERSHIP.PROPERTY_ID.eq(propertyId)).fetch(OwnershipRepository::toOwnership);
    }

    List<Ownership> findByOwner(long ownerContactId) {
        return select().where(OWNERSHIP.OWNER_CONTACT_ID.eq(ownerContactId)).fetch(OwnershipRepository::toOwnership);
    }

    Optional<Ownership> find(long propertyId, long ownershipId) {
        return select().where(OWNERSHIP.PROPERTY_ID.eq(propertyId), OWNERSHIP.ID.eq(ownershipId))
                .fetchOptional(OwnershipRepository::toOwnership);
    }

    int countByUnit(long unitId) {
        return dsl.fetchCount(OWNERSHIP, OWNERSHIP.UNIT_ID.eq(unitId));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    /**
     * Locks the property row until the end of the transaction, so concurrent changes of its ownerships
     * cannot both pass the overlap check.
     */
    void lockProperty(long propertyId) {
        dsl.select(PROPERTY.ID).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).forNoKeyUpdate().fetch();
    }

    /** Another ownership of the same owner and scope whose period overlaps (both ends inclusive, empty = open). */
    boolean overlaps(long propertyId, OwnershipData data, Long excludedOwnershipId) {
        Condition other = excludedOwnershipId == null ? DSL.noCondition() : OWNERSHIP.ID.ne(excludedOwnershipId);
        return dsl.fetchExists(OWNERSHIP, OWNERSHIP.PROPERTY_ID.eq(propertyId),
                OWNERSHIP.UNIT_ID.isNotDistinctFrom(data.unitId()),
                OWNERSHIP.OWNER_CONTACT_ID.eq(data.ownerContactId()),
                overlapping(data), other);
    }

    /**
     * Another ownership of the same unit, of any owner, marked as recipient of letters whose period overlaps (both
     * ends inclusive, empty = open; requirement 215).
     */
    boolean recipientOverlaps(long propertyId, OwnershipData data, Long excludedOwnershipId) {
        Condition other = excludedOwnershipId == null ? DSL.noCondition() : OWNERSHIP.ID.ne(excludedOwnershipId);
        return dsl.fetchExists(OWNERSHIP, OWNERSHIP.PROPERTY_ID.eq(propertyId), OWNERSHIP.UNIT_ID.eq(data.unitId()),
                OWNERSHIP.LETTER_RECIPIENT.isTrue(), overlapping(data), other);
    }

    private static Condition overlapping(OwnershipData data) {
        Condition startsBeforeEnd = data.validTo() == null ? DSL.noCondition()
                : OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(data.validTo()));
        Condition endsAfterStart = data.validFrom() == null ? DSL.noCondition()
                : OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(data.validFrom()));
        return startsBeforeEnd.and(endsAfterStart);
    }

    long insert(long propertyId, OwnershipData data) {
        Map<Field<?>, Object> values = values(data);
        values.put(OWNERSHIP.PROPERTY_ID, propertyId);
        return dsl.insertInto(OWNERSHIP).set(values).returning(OWNERSHIP.ID).fetchSingle(OWNERSHIP.ID);
    }

    /** False if the ownership does not exist or has a different version. */
    boolean update(long propertyId, long ownershipId, int expectedVersion, OwnershipData data) {
        return dsl.update(OWNERSHIP).set(values(data))
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId), OWNERSHIP.ID.eq(ownershipId),
                        OWNERSHIP.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long propertyId, long ownershipId, int expectedVersion) {
        return dsl.deleteFrom(OWNERSHIP)
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId), OWNERSHIP.ID.eq(ownershipId),
                        OWNERSHIP.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(OWNERSHIP.fields())
                .select(PROPERTY.NAME, UNIT.NAME, CONTACT.DISPLAY_NAME)
                .from(OWNERSHIP)
                .join(PROPERTY).on(PROPERTY.ID.eq(OWNERSHIP.PROPERTY_ID))
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(OWNERSHIP.UNIT_ID));
    }

    /** All changeable columns, including nulls (a record would skip values equal to its initial null). */
    private static Map<Field<?>, Object> values(OwnershipData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(OWNERSHIP.UNIT_ID, d.unitId());
        values.put(OWNERSHIP.OWNER_CONTACT_ID, d.ownerContactId());
        values.put(OWNERSHIP.SHARE_NUMERATOR, d.shareNumerator());
        values.put(OWNERSHIP.SHARE_DENOMINATOR, d.shareDenominator());
        values.put(OWNERSHIP.VALID_FROM, d.validFrom());
        values.put(OWNERSHIP.VALID_TO, d.validTo());
        values.put(OWNERSHIP.LETTER_RECIPIENT, d.letterRecipient());
        return values;
    }

    private static Ownership toOwnership(Record r) {
        OwnershipData data = new OwnershipData(r.get(OWNERSHIP.UNIT_ID), r.get(OWNERSHIP.OWNER_CONTACT_ID),
                r.get(OWNERSHIP.SHARE_NUMERATOR), r.get(OWNERSHIP.SHARE_DENOMINATOR), r.get(OWNERSHIP.VALID_FROM),
                r.get(OWNERSHIP.VALID_TO), r.get(OWNERSHIP.LETTER_RECIPIENT));
        return new Ownership(r.get(OWNERSHIP.ID), r.get(OWNERSHIP.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(UNIT.NAME), r.get(CONTACT.DISPLAY_NAME), data, r.get(OWNERSHIP.VERSION));
    }
}
