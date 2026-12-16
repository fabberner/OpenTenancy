package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PRICE_INDEX_VALUE;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_INCREASE;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

/**
 * Rent increases and the consumer price index (requirement 010). Requires the tenant to be bound (row-level
 * security); audit fields and version: ADR-013.
 */
@Repository
class RentIncreaseRepository {

    private final DSLContext dsl;

    RentIncreaseRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Kind {
        INDEX,
        COMPARATIVE_RENT
    }

    enum Status {
        DRAFT,
        DECLARED,
        EFFECTIVE,
        REJECTED,
        CANCELLED
    }

    record RentIncrease(long id, long leaseId, Kind kind, Status status, BigDecimal currentBaseRent,
            BigDecimal newBaseRent, BigDecimal maxBaseRent, LocalDate indexOldMonth, BigDecimal indexOldValue,
            LocalDate indexNewMonth, BigDecimal indexNewValue, String justification, LocalDate receivedDate,
            LocalDate consentDeadline, LocalDate consentDate, LocalDate effectiveDate, Long rentTermId, int version) {

        boolean open() {
            return status == Status.DRAFT || status == Status.DECLARED;
        }
    }

    record IndexValue(LocalDate month, BigDecimal value, int version) {
    }

    // Price index

    List<IndexValue> indexValues() {
        return dsl.selectFrom(PRICE_INDEX_VALUE).orderBy(PRICE_INDEX_VALUE.MONTH.desc())
                .fetch(r -> new IndexValue(r.getMonth(), r.getValue(), r.getVersion()));
    }

    Optional<IndexValue> indexValue(LocalDate month) {
        return dsl.selectFrom(PRICE_INDEX_VALUE).where(PRICE_INDEX_VALUE.MONTH.eq(month))
                .fetchOptional(r -> new IndexValue(r.getMonth(), r.getValue(), r.getVersion()));
    }

    Optional<IndexValue> latestIndexValue() {
        return indexValues().stream().findFirst();
    }

    void saveIndexValue(LocalDate month, BigDecimal value) {
        dsl.insertInto(PRICE_INDEX_VALUE).set(PRICE_INDEX_VALUE.MONTH, month).set(PRICE_INDEX_VALUE.VALUE, value)
                .onConflict(PRICE_INDEX_VALUE.TENANT_ID, PRICE_INDEX_VALUE.MONTH).doUpdate()
                .set(PRICE_INDEX_VALUE.VALUE, value).execute();
    }

    boolean deleteIndexValue(LocalDate month) {
        return dsl.deleteFrom(PRICE_INDEX_VALUE).where(PRICE_INDEX_VALUE.MONTH.eq(month)).execute() == 1;
    }

    // Increases

    List<RentIncrease> findByLease(long leaseId) {
        return dsl.selectFrom(RENT_INCREASE).where(RENT_INCREASE.LEASE_ID.eq(leaseId))
                .orderBy(RENT_INCREASE.CREATED_AT.desc(), RENT_INCREASE.ID.desc())
                .fetch(RentIncreaseRepository::toIncrease);
    }

    List<RentIncrease> findOpen() {
        return dsl.selectFrom(RENT_INCREASE)
                .where(RENT_INCREASE.STATUS.in(Status.DRAFT.name(), Status.DECLARED.name()))
                .fetch(RentIncreaseRepository::toIncrease);
    }

    Optional<RentIncrease> findById(long id) {
        return dsl.selectFrom(RENT_INCREASE).where(RENT_INCREASE.ID.eq(id))
                .fetchOptional(RentIncreaseRepository::toIncrease);
    }

    Optional<RentIncrease> find(long leaseId, long id) {
        return dsl.selectFrom(RENT_INCREASE).where(RENT_INCREASE.LEASE_ID.eq(leaseId), RENT_INCREASE.ID.eq(id))
                .fetchOptional(RentIncreaseRepository::toIncrease);
    }

    /** The latest effective index increase of the lease, whose new index is the base of the next one. */
    Optional<RentIncrease> lastEffectiveIndex(long leaseId) {
        return dsl.selectFrom(RENT_INCREASE)
                .where(RENT_INCREASE.LEASE_ID.eq(leaseId), RENT_INCREASE.KIND.eq(Kind.INDEX.name()),
                        RENT_INCREASE.STATUS.eq(Status.EFFECTIVE.name()))
                .orderBy(RENT_INCREASE.EFFECTIVE_DATE.desc()).limit(1)
                .fetchOptional(RentIncreaseRepository::toIncrease);
    }

    long insert(long leaseId, Kind kind, BigDecimal current, BigDecimal newRent, BigDecimal max,
            LocalDate indexOldMonth, BigDecimal indexOldValue, LocalDate indexNewMonth, BigDecimal indexNewValue,
            String justification) {
        return dsl.insertInto(RENT_INCREASE)
                .set(RENT_INCREASE.LEASE_ID, leaseId)
                .set(RENT_INCREASE.KIND, kind.name())
                .set(RENT_INCREASE.STATUS, Status.DRAFT.name())
                .set(RENT_INCREASE.CURRENT_BASE_RENT, current)
                .set(RENT_INCREASE.NEW_BASE_RENT, newRent)
                .set(RENT_INCREASE.MAX_BASE_RENT, max)
                .set(RENT_INCREASE.INDEX_OLD_MONTH, indexOldMonth)
                .set(RENT_INCREASE.INDEX_OLD_VALUE, indexOldValue)
                .set(RENT_INCREASE.INDEX_NEW_MONTH, indexNewMonth)
                .set(RENT_INCREASE.INDEX_NEW_VALUE, indexNewValue)
                .set(RENT_INCREASE.JUSTIFICATION, justification)
                .returning(RENT_INCREASE.ID).fetchSingle(RENT_INCREASE.ID);
    }

    /** Records the declaration: date of receipt, deadlines, recalculated maximum, new status. */
    boolean declare(long id, int expectedVersion, LocalDate received, LocalDate effective, LocalDate consentDeadline,
            BigDecimal max, Status status, Long rentTermId) {
        return dsl.update(RENT_INCREASE)
                .set(RENT_INCREASE.RECEIVED_DATE, received)
                .set(RENT_INCREASE.EFFECTIVE_DATE, effective)
                .set(RENT_INCREASE.CONSENT_DEADLINE, consentDeadline)
                .set(RENT_INCREASE.MAX_BASE_RENT, max)
                .set(RENT_INCREASE.STATUS, status.name())
                .set(RENT_INCREASE.RENT_TERM_ID, rentTermId)
                .where(RENT_INCREASE.ID.eq(id), RENT_INCREASE.VERSION.eq(expectedVersion),
                        RENT_INCREASE.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    boolean consent(long id, int expectedVersion, LocalDate consentDate, long rentTermId) {
        return dsl.update(RENT_INCREASE)
                .set(RENT_INCREASE.CONSENT_DATE, consentDate)
                .set(RENT_INCREASE.STATUS, Status.EFFECTIVE.name())
                .set(RENT_INCREASE.RENT_TERM_ID, rentTermId)
                .where(RENT_INCREASE.ID.eq(id), RENT_INCREASE.VERSION.eq(expectedVersion),
                        RENT_INCREASE.STATUS.eq(Status.DECLARED.name()))
                .execute() == 1;
    }

    boolean setStatus(long id, int expectedVersion, List<Status> from, Status to) {
        return dsl.update(RENT_INCREASE).set(RENT_INCREASE.STATUS, to.name())
                .where(RENT_INCREASE.ID.eq(id), RENT_INCREASE.VERSION.eq(expectedVersion),
                        RENT_INCREASE.STATUS.in(from.stream().map(Enum::name).toList()))
                .execute() == 1;
    }

    /** Capping limit of the lease's property in percent. */
    int cappingLimit(long leaseId) {
        return dsl.select(PROPERTY.CAPPING_LIMIT_PERCENT).from(LEASE).join(PROPERTY)
                .on(PROPERTY.ID.eq(LEASE.PROPERTY_ID)).where(LEASE.ID.eq(leaseId)).fetchSingle().value1();
    }

    /** Whether one of the lease's units is subsidized housing (cost rent; increases are not supported). */
    boolean subsidized(long leaseId) {
        return dsl.fetchExists(dsl.selectOne().from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId), UNIT.SUBSIDIZED_HOUSING.isTrue()));
    }

    private static RentIncrease toIncrease(Record r) {
        return new RentIncrease(r.get(RENT_INCREASE.ID), r.get(RENT_INCREASE.LEASE_ID),
                Kind.valueOf(r.get(RENT_INCREASE.KIND)), Status.valueOf(r.get(RENT_INCREASE.STATUS)),
                r.get(RENT_INCREASE.CURRENT_BASE_RENT), r.get(RENT_INCREASE.NEW_BASE_RENT),
                r.get(RENT_INCREASE.MAX_BASE_RENT), r.get(RENT_INCREASE.INDEX_OLD_MONTH),
                r.get(RENT_INCREASE.INDEX_OLD_VALUE), r.get(RENT_INCREASE.INDEX_NEW_MONTH),
                r.get(RENT_INCREASE.INDEX_NEW_VALUE), r.get(RENT_INCREASE.JUSTIFICATION),
                r.get(RENT_INCREASE.RECEIVED_DATE), r.get(RENT_INCREASE.CONSENT_DEADLINE),
                r.get(RENT_INCREASE.CONSENT_DATE), r.get(RENT_INCREASE.EFFECTIVE_DATE),
                r.get(RENT_INCREASE.RENT_TERM_ID), r.get(RENT_INCREASE.VERSION));
    }
}
