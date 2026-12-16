package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_STATEMENT_IMPORT;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.BUDGET_UNIT_AMOUNT;
import static org.opentenancy.jooq.Tables.BUDGET;
import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.accounting.Allocator.Allocation;
import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.tenancy.RentComponentType;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Payments, their allocation to charges and bank statement imports (requirement 008). Requires the tenant to be
 * bound (row-level security); audit fields and version: ADR-013.
 */
@Repository
class PaymentRepository {

    private static final char LIKE_ESCAPE = '\\';

    /** Amount of a payment allocated to charges. */
    static final Field<BigDecimal> ALLOCATED = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT),
            BigDecimal.ZERO)).from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.PAYMENT_ID.eq(PAYMENT.ID)))
            .as("allocated");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "bookingDate", PAYMENT.BOOKING_DATE,
            "amount", PAYMENT.AMOUNT,
            "counterparty", DSL.lower(PAYMENT.COUNTERPARTY_NAME)), "bookingDate", PAYMENT.ID);

    private final DSLContext dsl;

    PaymentRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A payment with the amount allocated to charges; the rest of an assigned payment is credit. */
    record Payment(long id, Long bankAccountId, String bankAccountName, Long importId, LocalDate bookingDate,
            LocalDate valueDate, BigDecimal amount, PaymentDirection direction, String counterpartyName,
            String counterpartyIban, String purpose, String bankReference, String source, PaymentStatus status,
            Long leaseId, Long unitAccountId, BigDecimal allocated, int version, Long splitFromPaymentId) {

        BigDecimal unallocated() {
            return amount.subtract(allocated);
        }

        @Override
        public String toString() {
            return "Payment[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /**
     * @param propertyId payments assigned to a lease or unit account of the property, and open payments on an account
     *                   used for it or for all properties (requirement 115)
     */
    record Filter(PaymentStatus status, PaymentDirection direction, Long bankAccountId, Long leaseId,
            Long unitAccountId, LocalDate from, LocalDate to, Long propertyId) {

        Filter(PaymentStatus status, PaymentDirection direction, Long bankAccountId, Long leaseId,
                Long unitAccountId, LocalDate from, LocalDate to) {
            this(status, direction, bankAccountId, leaseId, unitAccountId, from, to, null);
        }

        Filter(PaymentStatus status, PaymentDirection direction, Long bankAccountId, Long leaseId,
                Long unitAccountId) {
            this(status, direction, bankAccountId, leaseId, unitAccountId, null, null);
        }

        Filter(PaymentStatus status, PaymentDirection direction, Long bankAccountId, Long leaseId) {
            this(status, direction, bankAccountId, leaseId, null);
        }
    }

    /** A unit account that can receive payments, with its owners (personal data) and current house money. */
    record UnitAccountPayer(long unitAccountId, String reference, List<String> ownerNames, List<String> ownerIbans,
            BigDecimal monthlyHouseMoney) {

        @Override
        public String toString() {
            return "UnitAccountPayer[unitAccountId=" + unitAccountId + ", redacted]";
        }
    }

    /** Reference, property and unit of unit accounts, for showing them with payments. */
    record UnitAccountLabel(long unitAccountId, String reference, String propertyName, String unitName) {
    }

    Map<Long, UnitAccountLabel> unitAccountLabels(java.util.Collection<Long> ids) {
        Map<Long, UnitAccountLabel> labels = new HashMap<>();
        dsl.select(UNIT_ACCOUNT.ID, UNIT_ACCOUNT.REFERENCE, PROPERTY.NAME, UNIT.NAME).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(UNIT_ACCOUNT.ID.in(ids))
                .forEach(r -> labels.put(r.value1(), new UnitAccountLabel(r.value1(), r.value2(), r.value3(),
                        r.value4())));
        return labels;
    }

    /** Payments of a property: assigned to one of its leases or unit accounts, or open on an account for it. */
    private static Condition ofProperty(long propertyId) {
        Condition assigned = PAYMENT.LEASE_ID.in(DSL.select(LEASE.ID).from(LEASE).where(LEASE.PROPERTY_ID.eq(propertyId)))
                .or(PAYMENT.UNIT_ACCOUNT_ID.in(DSL.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT)
                        .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                        .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                        .where(BUILDING.PROPERTY_ID.eq(propertyId))));
        Condition unassigned = PAYMENT.LEASE_ID.isNull().and(PAYMENT.UNIT_ACCOUNT_ID.isNull())
                .and(PAYMENT.BANK_ACCOUNT_ID.in(DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID)
                                .from(MANAGED_BANK_ACCOUNT_PROPERTY)
                                .where(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID.eq(propertyId)))
                        .or(PAYMENT.BANK_ACCOUNT_ID.notIn(DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID)
                                .from(MANAGED_BANK_ACCOUNT_PROPERTY))));
        return assigned.or(unassigned);
    }

    /** The property of a lease or unit account, empty if it does not exist. */
    Optional<Long> propertyOf(Debtor debtor) {
        if (debtor.isLease()) {
            return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(debtor.id()))
                    .fetchOptional(LEASE.PROPERTY_ID);
        }
        return dsl.select(BUILDING.PROPERTY_ID).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT_ACCOUNT.ID.eq(debtor.id()))
                .fetchOptional(BUILDING.PROPERTY_ID);
    }

    /** The property of every lease. */
    Map<Long, Long> leaseProperties() {
        return dsl.select(LEASE.ID, LEASE.PROPERTY_ID).from(LEASE).fetchMap(LEASE.ID, LEASE.PROPERTY_ID);
    }

    /** The property of every unit account. */
    Map<Long, Long> unitAccountProperties() {
        return dsl.select(UNIT_ACCOUNT.ID, BUILDING.PROPERTY_ID).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .fetchMap(UNIT_ACCOUNT.ID, BUILDING.PROPERTY_ID);
    }

    boolean unitAccountExists(long unitAccountId) {
        return dsl.fetchExists(UNIT_ACCOUNT, UNIT_ACCOUNT.ID.eq(unitAccountId));
    }

    /** Current unit accounts (not ended before the day) with the owners of their period (ADR-020). */
    List<UnitAccountPayer> unitAccountPayers(LocalDate day) {
        List<UnitAccountPayer> result = new ArrayList<>();
        dsl.select(UNIT_ACCOUNT.ID, UNIT_ACCOUNT.REFERENCE, UNIT_ACCOUNT.UNIT_ID, UNIT_ACCOUNT.VALID_FROM,
                        UNIT_ACCOUNT.VALID_TO)
                .from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.VALID_TO.isNull().or(UNIT_ACCOUNT.VALID_TO.ge(day)))
                .orderBy(UNIT_ACCOUNT.REFERENCE)
                .forEach(r -> {
                    Condition owners = OWNERSHIP.UNIT_ID.eq(r.value3())
                            .and(OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(r.value4())))
                            .and(r.value5() == null ? DSL.noCondition()
                                    : OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(r.value5())));
                    List<String> names = dsl.selectDistinct(CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                            .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID)).where(owners)
                            .fetch(CONTACT.DISPLAY_NAME);
                    List<String> ibans = dsl.selectDistinct(BANK_ACCOUNT.IBAN).from(OWNERSHIP)
                            .join(BANK_ACCOUNT).on(BANK_ACCOUNT.CONTACT_ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                            .where(owners).fetch(BANK_ACCOUNT.IBAN);
                    BigDecimal monthly = dsl.select(BUDGET_UNIT_AMOUNT.MONTHLY).from(BUDGET_UNIT_AMOUNT)
                            .join(BUDGET).on(BUDGET.ID.eq(BUDGET_UNIT_AMOUNT.BUDGET_ID))
                            .where(BUDGET_UNIT_AMOUNT.UNIT_ID.eq(r.value3()), BUDGET.STATUS.eq("ACTIVE"))
                            .orderBy(BUDGET.ACTIVE_FROM.desc()).limit(1).fetchOptional(BUDGET_UNIT_AMOUNT.MONTHLY)
                            .orElse(null);
                    result.add(new UnitAccountPayer(r.value1(), r.value2(), names, ibans, monthly));
                });
        return result;
    }

    PageResponse<Payment> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.status() != null) {
            conditions.add(PAYMENT.STATUS.eq(filter.status().name()));
        }
        if (filter.direction() != null) {
            conditions.add(PAYMENT.DIRECTION.eq(filter.direction().name()));
        }
        if (filter.bankAccountId() != null) {
            conditions.add(PAYMENT.BANK_ACCOUNT_ID.eq(filter.bankAccountId()));
        }
        if (filter.leaseId() != null) {
            conditions.add(PAYMENT.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.unitAccountId() != null) {
            conditions.add(PAYMENT.UNIT_ACCOUNT_ID.eq(filter.unitAccountId()));
        }
        if (filter.propertyId() != null) {
            conditions.add(ofProperty(filter.propertyId()));
        }
        if (filter.leaseId() == null && filter.unitAccountId() == null) {
            // The bank's view: a split payment is one row, its parts appear in the accounts (decision 606).
            conditions.add(PAYMENT.SPLIT_FROM_PAYMENT_ID.isNull());
        }
        if (filter.from() != null) {
            conditions.add(PAYMENT.BOOKING_DATE.ge(filter.from()));
        }
        if (filter.to() != null) {
            conditions.add(PAYMENT.BOOKING_DATE.le(filter.to()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(PAYMENT.COUNTERPARTY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PAYMENT.PURPOSE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PAYMENT.COUNTERPARTY_IBAN.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        List<Payment> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(PaymentRepository::toPayment);
        return PageResponse.of(items, query, dsl.fetchCount(PAYMENT, where));
    }

    Optional<Payment> find(long id) {
        return select().where(PAYMENT.ID.eq(id)).fetchOptional(PaymentRepository::toPayment);
    }

    /** Incoming payments of the lease that still have credit, oldest first. */
    List<Payment> withCredit(long leaseId) {
        return withCredit(Debtor.lease(leaseId));
    }

    /** Incoming payments of the debtor that still have credit, oldest first. */
    List<Payment> withCredit(Debtor debtor) {
        return select().where(debtor.payments(), PAYMENT.STATUS.eq(PaymentStatus.PARTIALLY_ALLOCATED.name()))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID).fetch(PaymentRepository::toPayment);
    }

    /** Sum of the payments assigned to the lease (allocated and credit). */
    BigDecimal sumAssigned(long leaseId) {
        return dsl.select(DSL.coalesce(DSL.sum(PAYMENT.AMOUNT), BigDecimal.ZERO)).from(PAYMENT)
                .where(PAYMENT.LEASE_ID.eq(leaseId), PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()))
                .fetchSingle().value1();
    }

    /**
     * Open charges of the lease: amount minus what is allocated to them. Negative corrections reduce the open
     * amount of the charges of the same type, component and month (latest due date first), so a payment is never
     * allocated to rent that was corrected away.
     */
    List<OpenCharge> openCharges(long leaseId) {
        return openCharges(CHARGE.LEASE_ID.eq(leaseId)).getOrDefault(leaseId, List.of());
    }

    /** Open charges of a lease or unit account (ADR-020). */
    List<OpenCharge> openCharges(Debtor debtor) {
        return openCharges(debtor.charges(), debtor.isLease() ? CHARGE.LEASE_ID : CHARGE.UNIT_ACCOUNT_ID)
                .getOrDefault(debtor.id(), List.of());
    }

    /** The open charges of all leases matching the condition on the charge, by lease (one query). */
    Map<Long, List<OpenCharge>> openCharges(Condition charges) {
        return openCharges(charges, CHARGE.LEASE_ID);
    }

    /** The open charges matching the condition, grouped by the debtor column. */
    Map<Long, List<OpenCharge>> openCharges(Condition charges, Field<Long> debtor) {
        Field<BigDecimal> paid = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT),
                BigDecimal.ZERO)).from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)));
        Map<Long, List<ChargeRow>> byLease = new java.util.LinkedHashMap<>();
        dsl.select(CHARGE.ID, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE, CHARGE.DUE_DATE, CHARGE.AMOUNT, paid,
                        CHARGE.PERIOD_FROM, debtor)
                .from(CHARGE).where(charges).orderBy(debtor, CHARGE.DUE_DATE, CHARGE.ID)
                .forEach(r -> {
                    String component = r.value3();
                    OpenCharge charge = new OpenCharge(r.value1(), ChargeType.valueOf(r.value2()),
                            component == null ? null : RentComponentType.valueOf(component), r.value4(),
                            r.value5().subtract(r.value6()));
                    byLease.computeIfAbsent(r.value8(), k -> new ArrayList<>()).add(new ChargeRow(charge,
                            r.value2() + "/" + component + "/" + YearMonth.from(r.value7())));
                });
        Map<Long, List<OpenCharge>> result = new java.util.LinkedHashMap<>();
        byLease.forEach((leaseId, rows) -> result.put(leaseId, net(rows)));
        return result;
    }

    private record ChargeRow(OpenCharge charge, String group) {
    }

    /**
     * Negative corrections reduce the open amount of the charges of the same type, component and month (latest due
     * date first). The rows are ordered by due date.
     */
    private static List<OpenCharge> net(List<ChargeRow> rows) {
        Map<String, BigDecimal> negative = new HashMap<>();
        for (ChargeRow row : rows) {
            if (row.charge().open().signum() < 0) {
                negative.merge(row.group(), row.charge().open().negate(), BigDecimal::add);
            }
        }
        List<OpenCharge> result = new ArrayList<>();
        for (ChargeRow row : rows.reversed()) {
            OpenCharge c = row.charge();
            BigDecimal open = c.open().max(BigDecimal.ZERO);
            BigDecimal reduce = negative.getOrDefault(row.group(), BigDecimal.ZERO).min(open);
            if (reduce.signum() > 0) {
                negative.merge(row.group(), reduce.negate(), BigDecimal::add);
                open = open.subtract(reduce);
            }
            result.add(new OpenCharge(c.chargeId(), c.type(), c.rentComponentType(), c.dueDate(), open));
        }
        return result.reversed();
    }

    /** Whether the account already has a transaction with this bank reference. */
    boolean referenceExists(long bankAccountId, String bankReference) {
        return dsl.fetchExists(PAYMENT, PAYMENT.BANK_ACCOUNT_ID.eq(bankAccountId),
                PAYMENT.BANK_REFERENCE.eq(bankReference));
    }

    /**
     * Duplicate check without bank reference: same day, amount, direction, counterparty IBAN and purpose. The parts of
     * a split payment are not bank transactions; their original is compared.
     */
    boolean sameTransactionExists(long bankAccountId, StatementTransaction t) {
        return dsl.fetchExists(PAYMENT, PAYMENT.BANK_ACCOUNT_ID.eq(bankAccountId),
                PAYMENT.SPLIT_FROM_PAYMENT_ID.isNull(),
                PAYMENT.BOOKING_DATE.eq(t.bookingDate()), PAYMENT.AMOUNT.eq(t.amount()),
                PAYMENT.DIRECTION.eq(t.direction().name()),
                PAYMENT.COUNTERPARTY_IBAN.isNotDistinctFrom(t.counterpartyIban()),
                PAYMENT.PURPOSE.isNotDistinctFrom(t.purpose()));
    }

    long insert(Long bankAccountId, Long importId, StatementTransaction t, String source, Long leaseId) {
        return dsl.insertInto(PAYMENT)
                .set(PAYMENT.BANK_ACCOUNT_ID, bankAccountId)
                .set(PAYMENT.IMPORT_ID, importId)
                .set(PAYMENT.BOOKING_DATE, t.bookingDate())
                .set(PAYMENT.VALUE_DATE, t.valueDate())
                .set(PAYMENT.AMOUNT, t.amount())
                .set(PAYMENT.DIRECTION, t.direction().name())
                .set(PAYMENT.COUNTERPARTY_NAME, truncate(t.counterpartyName(), 200))
                .set(PAYMENT.COUNTERPARTY_IBAN, truncate(t.counterpartyIban(), 34))
                .set(PAYMENT.PURPOSE, truncate(t.purpose(), 1000))
                .set(PAYMENT.BANK_REFERENCE, truncate(t.bankReference(), 100))
                .set(PAYMENT.SOURCE, source)
                .set(PAYMENT.STATUS, PaymentStatus.OPEN.name())
                .set(PAYMENT.LEASE_ID, leaseId)
                .set(PAYMENT.END_TO_END_ID, truncate(t.endToEndId(), 35))
                .set(PAYMENT.RETURN_REASON, truncate(t.returnReason(), 4))
                .set(PAYMENT.CHARGES_AMOUNT, t.chargesAmount())
                .set(PAYMENT.BATCH_ID, truncate(t.batchId(), 35))
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
    }

    /**
     * A part of a split payment (requirement 214, L20): the account, dates, counterparty and purpose of the original,
     * no import and no bank reference.
     */
    long insertPart(Payment original, BigDecimal amount) {
        return dsl.insertInto(PAYMENT)
                .set(PAYMENT.BANK_ACCOUNT_ID, original.bankAccountId())
                .set(PAYMENT.BOOKING_DATE, original.bookingDate())
                .set(PAYMENT.VALUE_DATE, original.valueDate())
                .set(PAYMENT.AMOUNT, amount)
                .set(PAYMENT.DIRECTION, original.direction().name())
                .set(PAYMENT.COUNTERPARTY_NAME, original.counterpartyName())
                .set(PAYMENT.COUNTERPARTY_IBAN, original.counterpartyIban())
                .set(PAYMENT.PURPOSE, original.purpose())
                .set(PAYMENT.SOURCE, PaymentService.SPLIT)
                .set(PAYMENT.STATUS, PaymentStatus.OPEN.name())
                .set(PAYMENT.SPLIT_FROM_PAYMENT_ID, original.id())
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
    }

    /** The parts of split payments, in the order they were split. */
    List<Payment> parts(Collection<Long> originalIds) {
        return select().where(PAYMENT.SPLIT_FROM_PAYMENT_ID.in(originalIds)).orderBy(PAYMENT.ID)
                .fetch(PaymentRepository::toPayment);
    }

    /** The amounts of payments by ID, e.g. of the originals of parts. */
    Map<Long, BigDecimal> amounts(Collection<Long> ids) {
        return dsl.select(PAYMENT.ID, PAYMENT.AMOUNT).from(PAYMENT).where(PAYMENT.ID.in(ids))
                .fetchMap(PAYMENT.ID, PAYMENT.AMOUNT);
    }

    /** Deletes the parts of a split payment; their allocations go with them. */
    void deleteParts(long originalId) {
        dsl.deleteFrom(PAYMENT).where(PAYMENT.SPLIT_FROM_PAYMENT_ID.eq(originalId)).execute();
    }

    void insertAllocations(long paymentId, List<Allocation> allocations) {
        for (Allocation allocation : allocations) {
            dsl.insertInto(PAYMENT_ALLOCATION)
                    .set(PAYMENT_ALLOCATION.PAYMENT_ID, paymentId)
                    .set(PAYMENT_ALLOCATION.CHARGE_ID, allocation.chargeId())
                    .set(PAYMENT_ALLOCATION.AMOUNT, allocation.amount())
                    .onConflict(PAYMENT_ALLOCATION.PAYMENT_ID, PAYMENT_ALLOCATION.CHARGE_ID)
                    .doUpdate().set(PAYMENT_ALLOCATION.AMOUNT,
                            PAYMENT_ALLOCATION.AMOUNT.plus(DSL.excluded(PAYMENT_ALLOCATION.AMOUNT)))
                    .execute();
        }
    }

    /** Allocations of a payment by charge ID. */
    List<Allocation> allocations(long paymentId) {
        return dsl.select(PAYMENT_ALLOCATION.CHARGE_ID, PAYMENT_ALLOCATION.AMOUNT).from(PAYMENT_ALLOCATION)
                .where(PAYMENT_ALLOCATION.PAYMENT_ID.eq(paymentId)).orderBy(PAYMENT_ALLOCATION.ID)
                .fetch(r -> new Allocation(r.value1(), r.value2()));
    }

    void deleteAllocations(long paymentId) {
        dsl.deleteFrom(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.PAYMENT_ID.eq(paymentId)).execute();
    }

    /** Sets lease and status; the version check applies only to changes requested by users. */
    boolean assign(long paymentId, Integer expectedVersion, Long leaseId, PaymentStatus status) {
        return assignDebtor(paymentId, expectedVersion, leaseId == null ? null : Debtor.lease(leaseId), status);
    }

    /** Assigns the payment to the debtor (or to nobody) with the status. */
    boolean assignDebtor(long paymentId, Integer expectedVersion, Debtor debtor, PaymentStatus status) {
        Condition version = expectedVersion == null ? DSL.noCondition() : PAYMENT.VERSION.eq(expectedVersion);
        return dsl.update(PAYMENT)
                .set(PAYMENT.LEASE_ID, debtor == null ? null : debtor.leaseId())
                .set(PAYMENT.UNIT_ACCOUNT_ID, debtor == null ? null : debtor.unitAccountId())
                .set(PAYMENT.STATUS, status.name())
                .where(PAYMENT.ID.eq(paymentId), version).execute() == 1;
    }

    boolean delete(long paymentId, int expectedVersion) {
        return dsl.deleteFrom(PAYMENT).where(PAYMENT.ID.eq(paymentId), PAYMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Locks the payment row until the end of the transaction. */
    void lock(long paymentId) {
        dsl.select(PAYMENT.ID).from(PAYMENT).where(PAYMENT.ID.eq(paymentId)).forNoKeyUpdate().fetch();
    }

    // Imports

    boolean importExists(long bankAccountId, String fileHash) {
        return dsl.fetchExists(BANK_STATEMENT_IMPORT, BANK_STATEMENT_IMPORT.BANK_ACCOUNT_ID.eq(bankAccountId),
                BANK_STATEMENT_IMPORT.FILE_HASH.eq(fileHash));
    }

    long insertImport(long bankAccountId, String format, String fileName, String fileHash) {
        return dsl.insertInto(BANK_STATEMENT_IMPORT)
                .set(BANK_STATEMENT_IMPORT.BANK_ACCOUNT_ID, bankAccountId)
                .set(BANK_STATEMENT_IMPORT.FORMAT, format)
                .set(BANK_STATEMENT_IMPORT.FILE_NAME, fileName)
                .set(BANK_STATEMENT_IMPORT.FILE_HASH, fileHash)
                .set(BANK_STATEMENT_IMPORT.READ_COUNT, 0)
                .set(BANK_STATEMENT_IMPORT.SKIPPED_COUNT, 0)
                .set(BANK_STATEMENT_IMPORT.ALLOCATED_COUNT, 0)
                .set(BANK_STATEMENT_IMPORT.OPEN_COUNT, 0)
                .returning(BANK_STATEMENT_IMPORT.ID).fetchSingle(BANK_STATEMENT_IMPORT.ID);
    }

    /** Result of an import. */
    record ImportResult(long id, long bankAccountId, String format, String fileName, int read, int skipped,
            int allocated, int open, Instant importedAt) {

        @Override
        public String toString() {
            return "ImportResult[id=" + id + ", read=" + read + ", redacted]";
        }
    }

    ImportResult finishImport(long importId, int read, int skipped, int allocated, int open) {
        return dsl.update(BANK_STATEMENT_IMPORT)
                .set(BANK_STATEMENT_IMPORT.READ_COUNT, read)
                .set(BANK_STATEMENT_IMPORT.SKIPPED_COUNT, skipped)
                .set(BANK_STATEMENT_IMPORT.ALLOCATED_COUNT, allocated)
                .set(BANK_STATEMENT_IMPORT.OPEN_COUNT, open)
                .where(BANK_STATEMENT_IMPORT.ID.eq(importId))
                .returning()
                .fetchSingle(r -> new ImportResult(r.getId(), r.getBankAccountId(), r.getFormat(), r.getFileName(),
                        r.getReadCount(), r.getSkippedCount(), r.getAllocatedCount(), r.getOpenCount(),
                        r.getCreatedAt().toInstant()));
    }

    boolean accountHasPayments(long bankAccountId) {
        return dsl.fetchExists(PAYMENT, PAYMENT.BANK_ACCOUNT_ID.eq(bankAccountId));
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(PAYMENT.fields()).select(ALLOCATED, MANAGED_BANK_ACCOUNT.NAME)
                .from(PAYMENT)
                .leftJoin(MANAGED_BANK_ACCOUNT).on(MANAGED_BANK_ACCOUNT.ID.eq(PAYMENT.BANK_ACCOUNT_ID));
    }

    private static Payment toPayment(Record r) {
        return new Payment(r.get(PAYMENT.ID), r.get(PAYMENT.BANK_ACCOUNT_ID), r.get(MANAGED_BANK_ACCOUNT.NAME),
                r.get(PAYMENT.IMPORT_ID), r.get(PAYMENT.BOOKING_DATE), r.get(PAYMENT.VALUE_DATE),
                r.get(PAYMENT.AMOUNT), PaymentDirection.valueOf(r.get(PAYMENT.DIRECTION)),
                r.get(PAYMENT.COUNTERPARTY_NAME), r.get(PAYMENT.COUNTERPARTY_IBAN), r.get(PAYMENT.PURPOSE),
                r.get(PAYMENT.BANK_REFERENCE), r.get(PAYMENT.SOURCE), PaymentStatus.valueOf(r.get(PAYMENT.STATUS)),
                r.get(PAYMENT.LEASE_ID), r.get(PAYMENT.UNIT_ACCOUNT_ID), r.get(ALLOCATED), r.get(PAYMENT.VERSION),
                r.get(PAYMENT.SPLIT_FROM_PAYMENT_ID));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
