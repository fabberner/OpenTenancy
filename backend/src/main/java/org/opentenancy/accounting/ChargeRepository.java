package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.tenancy.RentComponentType;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Charges of leases. Requires the tenant to be bound (row-level security); audit fields and version: ADR-013. */
@Repository
class ChargeRepository {

    /** Paid part of a charge: the sum of the payment allocations to it (requirement 008). */
    static final Field<BigDecimal> PAID = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT),
            BigDecimal.ZERO)).from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID))).as("paid");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "dueDate", CHARGE.DUE_DATE,
            "periodFrom", CHARGE.PERIOD_FROM,
            "amount", CHARGE.AMOUNT), "dueDate", CHARGE.ID);

    private final DSLContext dsl;

    ChargeRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    PageResponse<Charge> findByLease(long leaseId, PageQuery query) {
        List<Charge> items = dsl.select(CHARGE.fields()).select(PAID).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId))
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(ChargeRepository::toCharge);
        return PageResponse.of(items, query, dsl.fetchCount(CHARGE, CHARGE.LEASE_ID.eq(leaseId)));
    }

    /**
     * Generated rent and deposit charges of the lease with their corrections, the input of the generator's
     * comparison. Dunning fees (requirement 009) are generated elsewhere and not compared.
     */
    List<Charge> findGenerated(long leaseId) {
        return dsl.select(CHARGE.fields()).select(PAID).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.ORIGIN.ne(ChargeOrigin.MANUAL.name()),
                        CHARGE.TYPE.in(ChargeType.RENT.name(), ChargeType.DEPOSIT.name()))
                .fetch(ChargeRepository::toCharge);
    }

    /** A new due date for a charge without payments (requirement 066). */
    void moveDueDate(long chargeId, LocalDate dueDate) {
        dsl.update(CHARGE).set(CHARGE.DUE_DATE, dueDate)
                .where(CHARGE.ID.eq(chargeId))
                .andNotExists(DSL.selectOne().from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)))
                .execute();
    }

    Optional<Charge> find(long leaseId, long chargeId) {
        return dsl.select(CHARGE.fields()).select(PAID).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.ID.eq(chargeId))
                .fetchOptional(ChargeRepository::toCharge);
    }

    /** A charge of a lease or unit account by ID. */
    Optional<Charge> find(Debtor debtor, long chargeId) {
        return dsl.select(CHARGE.fields()).select(PAID).from(CHARGE)
                .where(debtor.charges(), CHARGE.ID.eq(chargeId))
                .fetchOptional(ChargeRepository::toCharge);
    }

    /** The start of the period of every charge of the debtor, by charge ID. */
    Map<Long, LocalDate> periodsOf(Debtor debtor) {
        return dsl.select(CHARGE.ID, CHARGE.PERIOD_FROM).from(CHARGE).where(debtor.charges())
                .fetchMap(CHARGE.ID, CHARGE.PERIOD_FROM);
    }

    /** A charge of a unit account other than house money, e.g. the fee of a returned debit (requirement 181). */
    long insertUnitAccountCharge(long unitAccountId, ChargeType type, LocalDate day, BigDecimal amount,
            LocalDate due, String description) {
        return dsl.insertInto(CHARGE).set(CHARGE.UNIT_ACCOUNT_ID, unitAccountId)
                .set(CHARGE.TYPE, type.name()).set(CHARGE.ORIGIN, ChargeOrigin.MANUAL.name())
                .set(CHARGE.PERIOD_FROM, day).set(CHARGE.PERIOD_TO, day).set(CHARGE.AMOUNT, amount)
                .set(CHARGE.DUE_DATE, due).set(CHARGE.DESCRIPTION, description)
                .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
    }

    /** A dunning fee on a unit account (ADR-020). */
    long insertUnitAccountFee(long unitAccountId, LocalDate day, BigDecimal fee, LocalDate due, String name) {
        return dsl.insertInto(CHARGE).set(CHARGE.UNIT_ACCOUNT_ID, unitAccountId)
                .set(CHARGE.TYPE, ChargeType.DUNNING_FEE.name()).set(CHARGE.ORIGIN, ChargeOrigin.GENERATED.name())
                .set(CHARGE.PERIOD_FROM, day).set(CHARGE.PERIOD_TO, day).set(CHARGE.AMOUNT, fee)
                .set(CHARGE.DUE_DATE, due).set(CHARGE.DESCRIPTION, name)
                .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
    }

    /** The start of the period of every charge of the lease, by charge ID. */
    Map<Long, LocalDate> periodsOf(long leaseId) {
        return dsl.select(CHARGE.ID, CHARGE.PERIOD_FROM).from(CHARGE).where(CHARGE.LEASE_ID.eq(leaseId))
                .fetchMap(CHARGE.ID, CHARGE.PERIOD_FROM);
    }

    /** Sum of the charges due up to and including the day. */
    BigDecimal sumDue(long leaseId, LocalDate day) {
        return dsl.select(DSL.coalesce(DSL.sum(CHARGE.AMOUNT), BigDecimal.ZERO)).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.DUE_DATE.le(day)).fetchSingle().value1();
    }

    long insert(long leaseId, ChargeType type, RentComponentType component, ChargeOrigin origin, LocalDate periodFrom,
            LocalDate periodTo, BigDecimal amount, LocalDate dueDate, String description) {
        return dsl.insertInto(CHARGE)
                .set(CHARGE.LEASE_ID, leaseId)
                .set(CHARGE.TYPE, type.name())
                .set(CHARGE.RENT_COMPONENT_TYPE, component == null ? null : component.name())
                .set(CHARGE.ORIGIN, origin.name())
                .set(CHARGE.PERIOD_FROM, periodFrom)
                .set(CHARGE.PERIOD_TO, periodTo)
                .set(CHARGE.AMOUNT, amount)
                .set(CHARGE.DUE_DATE, dueDate)
                .set(CHARGE.DESCRIPTION, description)
                .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
    }

    /** Changes a manual charge; false if it does not exist or has a different version. */
    boolean updateManual(long leaseId, long chargeId, int expectedVersion, LocalDate periodFrom, LocalDate periodTo,
            BigDecimal amount, LocalDate dueDate, String description) {
        return dsl.update(CHARGE)
                .set(CHARGE.PERIOD_FROM, periodFrom)
                .set(CHARGE.PERIOD_TO, periodTo)
                .set(CHARGE.AMOUNT, amount)
                .set(CHARGE.DUE_DATE, dueDate)
                .set(CHARGE.DESCRIPTION, description)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.ID.eq(chargeId), CHARGE.VERSION.eq(expectedVersion),
                        CHARGE.ORIGIN.eq(ChargeOrigin.MANUAL.name()))
                .execute() == 1;
    }

    boolean deleteManual(long leaseId, long chargeId, int expectedVersion) {
        return dsl.deleteFrom(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.ID.eq(chargeId), CHARGE.VERSION.eq(expectedVersion),
                        CHARGE.ORIGIN.eq(ChargeOrigin.MANUAL.name()))
                .execute() == 1;
    }

    /** Accounting start of the current organization (row-level security shows only the own organization). */
    Optional<LocalDate> accountingStart() {
        return dsl.select(ORGANIZATION.ACCOUNTING_START_DATE).from(ORGANIZATION).fetchOptional()
                .map(Record1::value1);
    }

    private static Charge toCharge(Record r) {
        String component = r.get(CHARGE.RENT_COMPONENT_TYPE);
        return new Charge(r.get(CHARGE.ID), r.get(CHARGE.LEASE_ID), ChargeType.valueOf(r.get(CHARGE.TYPE)),
                component == null ? null : RentComponentType.valueOf(component),
                ChargeOrigin.valueOf(r.get(CHARGE.ORIGIN)), r.get(CHARGE.PERIOD_FROM), r.get(CHARGE.PERIOD_TO),
                r.get(CHARGE.AMOUNT), r.get(CHARGE.DUE_DATE), r.get(CHARGE.DESCRIPTION), r.get(PAID),
                r.get(CHARGE.VERSION));
    }
}
