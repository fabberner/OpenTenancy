package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.MANAGEMENT_FEE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.OWNER_PAYOUT;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT_ITEM;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT_LINE;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT_SHARE;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.accounting.OwnerStatementCalculator.BillFact;
import org.opentenancy.accounting.OwnerStatementCalculator.FeeRule;
import org.opentenancy.accounting.OwnerStatementCalculator.IncomePart;
import org.opentenancy.accounting.OwnerStatementCalculator.Item;
import org.opentenancy.accounting.OwnerStatementCalculator.Line;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnerShare;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnershipFact;
import org.opentenancy.accounting.OwnerStatementCalculator.PaymentFact;
import org.opentenancy.accounting.OwnerStatementCalculator.PayoutFact;
import org.opentenancy.accounting.OwnerStatementCalculator.SourceType;
import org.opentenancy.accounting.OwnerStatementCalculator.UnitFact;
import org.opentenancy.accounting.OwnerStatementCalculator.Warning;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Owner statements (requirement 023): the facts for the calculation, read from the tables of the accounting module
 * and, through jOOQ, of the property and tenancy modules; and the stored statements, shares, lines and items.
 */
@Repository
class OwnerStatementRepository {

    private static final org.opentenancy.jooq.tables.Contact VENDOR = CONTACT.as("vendor");

    enum Status {
        DRAFT,
        FINAL
    }

    record Statement(long id, long propertyId, String propertyName, LocalDate periodFrom, LocalDate periodTo,
            Status status, List<Warning> warnings, Instant calculatedAt, Instant finalizedAt, int version) {
    }

    private final DSLContext dsl;
    private final ObjectMapper json;

    OwnerStatementRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    // Statements

    long insert(long propertyId, LocalDate from, LocalDate to) {
        return dsl.insertInto(OWNER_STATEMENT)
                .set(OWNER_STATEMENT.PROPERTY_ID, propertyId)
                .set(OWNER_STATEMENT.PERIOD_FROM, from)
                .set(OWNER_STATEMENT.PERIOD_TO, to)
                .returning(OWNER_STATEMENT.ID).fetchSingle(OWNER_STATEMENT.ID);
    }

    Optional<Statement> find(long id) {
        return select().where(OWNER_STATEMENT.ID.eq(id)).fetchOptional(this::statement);
    }

    List<Statement> list(Long propertyId) {
        return select().where(propertyId == null ? DSL.noCondition() : OWNER_STATEMENT.PROPERTY_ID.eq(propertyId))
                .orderBy(OWNER_STATEMENT.PERIOD_FROM.desc(), PROPERTY.NAME, OWNER_STATEMENT.ID.desc())
                .fetch(this::statement);
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(OWNER_STATEMENT.fields()).select(PROPERTY.NAME).from(OWNER_STATEMENT)
                .join(PROPERTY).on(PROPERTY.ID.eq(OWNER_STATEMENT.PROPERTY_ID));
    }

    private Statement statement(Record r) {
        List<Warning> warnings = json.readValue(r.get(OWNER_STATEMENT.WARNINGS).data(),
                new TypeReference<List<Warning>>() { });
        return new Statement(r.get(OWNER_STATEMENT.ID), r.get(OWNER_STATEMENT.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(OWNER_STATEMENT.PERIOD_FROM), r.get(OWNER_STATEMENT.PERIOD_TO),
                Status.valueOf(r.get(OWNER_STATEMENT.STATUS)), warnings, instant(r.get(OWNER_STATEMENT.CALCULATED_AT)),
                instant(r.get(OWNER_STATEMENT.FINALIZED_AT)), r.get(OWNER_STATEMENT.VERSION));
    }

    /** Serializes changes of the property's statements (overlap checks, finalizing in order). */
    void lockProperty(long propertyId) {
        dsl.select(PROPERTY.ID).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).forNoKeyUpdate().fetch();
    }

    boolean overlaps(long propertyId, LocalDate from, LocalDate to) {
        return dsl.fetchExists(OWNER_STATEMENT, OWNER_STATEMENT.PROPERTY_ID.eq(propertyId),
                OWNER_STATEMENT.PERIOD_FROM.le(to), OWNER_STATEMENT.PERIOD_TO.ge(from));
    }

    boolean laterFinal(long propertyId, LocalDate from) {
        return dsl.fetchExists(OWNER_STATEMENT, OWNER_STATEMENT.PROPERTY_ID.eq(propertyId),
                OWNER_STATEMENT.STATUS.eq(Status.FINAL.name()), OWNER_STATEMENT.PERIOD_FROM.gt(from));
    }

    boolean saveResult(long id, List<Warning> warnings, Instant now) {
        return dsl.update(OWNER_STATEMENT)
                .set(OWNER_STATEMENT.WARNINGS, JSONB.valueOf(json.writeValueAsString(warnings)))
                .set(OWNER_STATEMENT.CALCULATED_AT, utc(now))
                .where(OWNER_STATEMENT.ID.eq(id), OWNER_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    boolean finalizeStatement(long id, int version, Instant now) {
        return dsl.update(OWNER_STATEMENT)
                .set(OWNER_STATEMENT.STATUS, Status.FINAL.name())
                .set(OWNER_STATEMENT.FINALIZED_AT, utc(now))
                .where(OWNER_STATEMENT.ID.eq(id), OWNER_STATEMENT.VERSION.eq(version),
                        OWNER_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(OWNER_STATEMENT)
                .where(OWNER_STATEMENT.ID.eq(id), OWNER_STATEMENT.VERSION.eq(version),
                        OWNER_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    // Calculation results

    void replaceShares(long statementId, List<OwnerShare> shares, List<Item> items) {
        dsl.deleteFrom(OWNER_STATEMENT_SHARE).where(OWNER_STATEMENT_SHARE.STATEMENT_ID.eq(statementId)).execute();
        dsl.deleteFrom(OWNER_STATEMENT_ITEM).where(OWNER_STATEMENT_ITEM.STATEMENT_ID.eq(statementId)).execute();
        for (OwnerShare share : shares) {
            long shareId = dsl.insertInto(OWNER_STATEMENT_SHARE)
                    .set(OWNER_STATEMENT_SHARE.STATEMENT_ID, statementId)
                    .set(OWNER_STATEMENT_SHARE.OWNER_CONTACT_ID, share.ownerId())
                    .set(OWNER_STATEMENT_SHARE.OPENING_BALANCE, share.openingBalance())
                    .set(OWNER_STATEMENT_SHARE.INCOME, share.income())
                    .set(OWNER_STATEMENT_SHARE.EXPENSES, share.expenses())
                    .set(OWNER_STATEMENT_SHARE.MANAGEMENT_FEE, share.managementFee())
                    .set(OWNER_STATEMENT_SHARE.MANAGEMENT_FEE_VAT, share.managementFeeVat())
                    .set(OWNER_STATEMENT_SHARE.CORRECTIONS, share.corrections())
                    .set(OWNER_STATEMENT_SHARE.PAYOUTS, share.payouts())
                    .set(OWNER_STATEMENT_SHARE.CLOSING_BALANCE, share.closingBalance())
                    .returning(OWNER_STATEMENT_SHARE.ID).fetchSingle(OWNER_STATEMENT_SHARE.ID);
            int position = 0;
            for (Line line : share.lines()) {
                dsl.insertInto(OWNER_STATEMENT_LINE)
                        .set(OWNER_STATEMENT_LINE.SHARE_ID, shareId)
                        .set(OWNER_STATEMENT_LINE.POSITION, position++)
                        .set(OWNER_STATEMENT_LINE.KIND, line.kind().name())
                        .set(OWNER_STATEMENT_LINE.CATEGORY, line.category())
                        .set(OWNER_STATEMENT_LINE.LEASE_ID, line.leaseId())
                        .set(OWNER_STATEMENT_LINE.BILL_ID, line.billId())
                        .set(OWNER_STATEMENT_LINE.PAYMENT_ID, line.paymentId())
                        .set(OWNER_STATEMENT_LINE.COST_TYPE_ID, line.costTypeId())
                        .set(OWNER_STATEMENT_LINE.UNIT_COUNT, line.unitCount())
                        .set(OWNER_STATEMENT_LINE.ITEM_DATE, line.itemDate())
                        .set(OWNER_STATEMENT_LINE.SHARE_NUMERATOR, line.shareNumerator())
                        .set(OWNER_STATEMENT_LINE.SHARE_DENOMINATOR, line.shareDenominator())
                        .set(OWNER_STATEMENT_LINE.TOTAL_AMOUNT, line.total())
                        .set(OWNER_STATEMENT_LINE.SHARE_AMOUNT, line.share())
                        .execute();
            }
        }
        for (Item item : items) {
            dsl.insertInto(OWNER_STATEMENT_ITEM)
                    .set(OWNER_STATEMENT_ITEM.STATEMENT_ID, statementId)
                    .set(OWNER_STATEMENT_ITEM.SOURCE_TYPE, item.sourceType().name())
                    .set(OWNER_STATEMENT_ITEM.SOURCE_ID, item.sourceId())
                    .set(OWNER_STATEMENT_ITEM.OWNER_CONTACT_ID, item.ownerId())
                    .set(OWNER_STATEMENT_ITEM.AMOUNT, item.amount())
                    .execute();
        }
    }

    // Views

    /** An owner's share as shown; the owner's name is personal data. */
    record ShareView(long id, long statementId, long ownerId, String ownerName, BigDecimal openingBalance,
            BigDecimal income, BigDecimal expenses, BigDecimal managementFee, BigDecimal managementFeeVat,
            BigDecimal corrections, BigDecimal payouts, BigDecimal closingBalance, Long documentId,
            LocalDate sentDate, int version) {

        @Override
        public String toString() {
            return "ShareView[id=" + id + ", statementId=" + statementId + ", redacted]";
        }
    }

    /** A line with the texts needed to show it (lease reference, vendor and invoice, cost type, payee). */
    record LineView(long id, long shareId, OwnerStatementCalculator.Kind kind, String category, Long leaseId,
            String leaseReference, Long billId, String invoiceNumber, String vendorName, Long costTypeId,
            String costTypeName, Long paymentId, String counterpartyName, Integer unitCount, LocalDate itemDate,
            int shareNumerator, int shareDenominator, BigDecimal total, BigDecimal share) {

        @Override
        public String toString() {
            return "LineView[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    List<ShareView> shares(long statementId) {
        return dsl.select(OWNER_STATEMENT_SHARE.fields()).select(CONTACT.DISPLAY_NAME)
                .from(OWNER_STATEMENT_SHARE).join(CONTACT).on(CONTACT.ID.eq(OWNER_STATEMENT_SHARE.OWNER_CONTACT_ID))
                .where(OWNER_STATEMENT_SHARE.STATEMENT_ID.eq(statementId))
                .orderBy(CONTACT.DISPLAY_NAME, OWNER_STATEMENT_SHARE.ID)
                .fetch(OwnerStatementRepository::share);
    }

    Optional<ShareView> share(long statementId, long shareId) {
        return dsl.select(OWNER_STATEMENT_SHARE.fields()).select(CONTACT.DISPLAY_NAME)
                .from(OWNER_STATEMENT_SHARE).join(CONTACT).on(CONTACT.ID.eq(OWNER_STATEMENT_SHARE.OWNER_CONTACT_ID))
                .where(OWNER_STATEMENT_SHARE.STATEMENT_ID.eq(statementId), OWNER_STATEMENT_SHARE.ID.eq(shareId))
                .fetchOptional(OwnerStatementRepository::share);
    }

    private static ShareView share(Record r) {
        return new ShareView(r.get(OWNER_STATEMENT_SHARE.ID), r.get(OWNER_STATEMENT_SHARE.STATEMENT_ID),
                r.get(OWNER_STATEMENT_SHARE.OWNER_CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                r.get(OWNER_STATEMENT_SHARE.OPENING_BALANCE), r.get(OWNER_STATEMENT_SHARE.INCOME),
                r.get(OWNER_STATEMENT_SHARE.EXPENSES), r.get(OWNER_STATEMENT_SHARE.MANAGEMENT_FEE),
                r.get(OWNER_STATEMENT_SHARE.MANAGEMENT_FEE_VAT), r.get(OWNER_STATEMENT_SHARE.CORRECTIONS),
                r.get(OWNER_STATEMENT_SHARE.PAYOUTS), r.get(OWNER_STATEMENT_SHARE.CLOSING_BALANCE),
                r.get(OWNER_STATEMENT_SHARE.DOCUMENT_ID), r.get(OWNER_STATEMENT_SHARE.SENT_DATE),
                r.get(OWNER_STATEMENT_SHARE.VERSION));
    }

    List<LineView> lines(long shareId) {
        return dsl.select(OWNER_STATEMENT_LINE.fields())
                .select(LEASE.REFERENCE, BILL.INVOICE_NUMBER, VENDOR.DISPLAY_NAME, COST_TYPE.NAME,
                        PAYMENT.COUNTERPARTY_NAME)
                .from(OWNER_STATEMENT_LINE)
                .leftJoin(LEASE).on(LEASE.ID.eq(OWNER_STATEMENT_LINE.LEASE_ID))
                .leftJoin(BILL).on(BILL.ID.eq(OWNER_STATEMENT_LINE.BILL_ID))
                .leftJoin(VENDOR).on(VENDOR.ID.eq(BILL.VENDOR_CONTACT_ID))
                .leftJoin(COST_TYPE).on(COST_TYPE.ID.eq(DSL.coalesce(OWNER_STATEMENT_LINE.COST_TYPE_ID,
                        BILL.COST_TYPE_ID)))
                .leftJoin(PAYMENT).on(PAYMENT.ID.eq(OWNER_STATEMENT_LINE.PAYMENT_ID))
                .where(OWNER_STATEMENT_LINE.SHARE_ID.eq(shareId))
                .orderBy(OWNER_STATEMENT_LINE.POSITION)
                .fetch(r -> new LineView(r.get(OWNER_STATEMENT_LINE.ID), r.get(OWNER_STATEMENT_LINE.SHARE_ID),
                        OwnerStatementCalculator.Kind.valueOf(r.get(OWNER_STATEMENT_LINE.KIND)),
                        r.get(OWNER_STATEMENT_LINE.CATEGORY), r.get(OWNER_STATEMENT_LINE.LEASE_ID),
                        r.get(LEASE.REFERENCE), r.get(OWNER_STATEMENT_LINE.BILL_ID), r.get(BILL.INVOICE_NUMBER),
                        r.get(VENDOR.DISPLAY_NAME), r.get(COST_TYPE.ID),
                        r.get(COST_TYPE.NAME), r.get(OWNER_STATEMENT_LINE.PAYMENT_ID),
                        r.get(PAYMENT.COUNTERPARTY_NAME), r.get(OWNER_STATEMENT_LINE.UNIT_COUNT),
                        r.get(OWNER_STATEMENT_LINE.ITEM_DATE), r.get(OWNER_STATEMENT_LINE.SHARE_NUMERATOR),
                        r.get(OWNER_STATEMENT_LINE.SHARE_DENOMINATOR), r.get(OWNER_STATEMENT_LINE.TOTAL_AMOUNT),
                        r.get(OWNER_STATEMENT_LINE.SHARE_AMOUNT)));
    }

    boolean setDocument(long shareId, long documentId) {
        return dsl.update(OWNER_STATEMENT_SHARE).set(OWNER_STATEMENT_SHARE.DOCUMENT_ID, documentId)
                .where(OWNER_STATEMENT_SHARE.ID.eq(shareId)).execute() == 1;
    }

    boolean setSent(long shareId, int version, LocalDate date) {
        return dsl.update(OWNER_STATEMENT_SHARE).set(OWNER_STATEMENT_SHARE.SENT_DATE, date)
                .where(OWNER_STATEMENT_SHARE.ID.eq(shareId), OWNER_STATEMENT_SHARE.VERSION.eq(version)).execute() == 1;
    }

    // Facts for the calculation

    List<OwnershipFact> ownerships(long propertyId) {
        return dsl.selectFrom(OWNERSHIP).where(OWNERSHIP.PROPERTY_ID.eq(propertyId))
                .fetch(r -> new OwnershipFact(r.getOwnerContactId(), r.getUnitId(), r.getShareNumerator(),
                        r.getShareDenominator(), r.getValidFrom(), r.getValidTo()));
    }

    List<UnitFact> units(long propertyId) {
        return dsl.select(UNIT.ID, UNIT.TYPE, UNIT.NAME).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId)).orderBy(UNIT.NAME, UNIT.ID)
                .fetch(r -> new UnitFact(r.value1(), r.value2(), r.value3()));
    }

    List<FeeRule> fees(long propertyId) {
        return dsl.selectFrom(MANAGEMENT_FEE).where(MANAGEMENT_FEE.PROPERTY_ID.eq(propertyId))
                .fetch(r -> new FeeRule(r.getUnitType(), r.getMonthlyNetAmount(), r.getValidFrom()));
    }

    /**
     * Incoming payments assigned to leases of the property, booked in the period, with the parts they paid by
     * category; deposits are trust money and left out, the unallocated rest is the tenant's credit.
     */
    List<PaymentFact> payments(long propertyId, LocalDate from, LocalDate to) {
        Map<Long, List<Long>> units = new HashMap<>();
        dsl.select(LEASE_UNIT.LEASE_ID, LEASE_UNIT.UNIT_ID).from(LEASE_UNIT).join(LEASE)
                .on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID)).where(LEASE.PROPERTY_ID.eq(propertyId))
                .orderBy(LEASE_UNIT.UNIT_ID)
                .forEach(r -> units.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        Condition paid = PAYMENT.DIRECTION.eq(PaymentDirection.IN.name())
                .and(PAYMENT.STATUS.ne(PaymentStatus.IGNORED.name()))
                .and(PAYMENT.BOOKING_DATE.between(from, to))
                .and(LEASE.PROPERTY_ID.eq(propertyId));
        Map<Long, Map<String, BigDecimal>> parts = new LinkedHashMap<>();
        dsl.select(PAYMENT_ALLOCATION.PAYMENT_ID, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE,
                        DSL.sum(PAYMENT_ALLOCATION.AMOUNT))
                .from(PAYMENT_ALLOCATION).join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                .join(LEASE).on(LEASE.ID.eq(PAYMENT.LEASE_ID))
                .where(paid)
                .groupBy(PAYMENT_ALLOCATION.PAYMENT_ID, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE)
                .forEach(r -> parts.computeIfAbsent(r.value1(), k -> new LinkedHashMap<>())
                        .merge(category(r.value2(), r.value3()), r.value4(), BigDecimal::add));
        List<PaymentFact> payments = new ArrayList<>();
        dsl.select(PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.LEASE_ID, LEASE.REFERENCE)
                .from(PAYMENT).join(LEASE).on(LEASE.ID.eq(PAYMENT.LEASE_ID))
                .where(paid)
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .forEach(r -> {
                    Map<String, BigDecimal> byCategory = parts.getOrDefault(r.value1(), Map.of());
                    BigDecimal allocated = byCategory.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                    List<IncomePart> income = new ArrayList<>();
                    byCategory.forEach((category, amount) -> {
                        if (!"DEPOSIT".equals(category) && amount.signum() != 0) {
                            income.add(new IncomePart(category, amount));
                        }
                    });
                    BigDecimal credit = r.value3().subtract(allocated);
                    if (credit.signum() > 0) {
                        income.add(new IncomePart("CREDIT", credit));
                    }
                    if (!income.isEmpty()) {
                        payments.add(new PaymentFact(r.value1(), r.value2(), r.value4(), r.value5(),
                                units.getOrDefault(r.value4(), List.of()), income));
                    }
                });
        return payments;
    }

    /** Category of an income line: base rent, prepayments, other rent components, balances, fees, other. */
    static String category(String chargeType, String rentComponent) {
        return switch (chargeType) {
            case "RENT" -> switch (rentComponent == null ? "" : rentComponent) {
                case "BASE_RENT" -> "BASE_RENT";
                case "UTILITY_PREPAYMENT", "HEATING_PREPAYMENT" -> "PREPAYMENTS";
                default -> "OTHER_RENT";
            };
            case "DEPOSIT" -> "DEPOSIT";
            case "STATEMENT_BALANCE" -> "STATEMENT_BALANCE";
            case "DUNNING_FEE" -> "FEES";
            default -> "OTHER";
        };
    }

    /**
     * House money of the property's WEG units that are let in the month it is charged for, due in the period: paid
     * from the collected rents, an expense of the owners (decision 115).
     */
    List<OwnerStatementCalculator.HouseMoneyFact> houseMoney(long propertyId, LocalDate from, LocalDate to) {
        var let = DSL.exists(DSL.selectOne().from(LEASE_UNIT).join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE_UNIT.UNIT_ID.eq(UNIT_ACCOUNT.UNIT_ID), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.START_DATE.le(CHARGE.PERIOD_TO),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(CHARGE.PERIOD_FROM))));
        return dsl.select(CHARGE.ID, CHARGE.DUE_DATE, UNIT_ACCOUNT.UNIT_ID, CHARGE.AMOUNT).from(CHARGE)
                .join(UNIT_ACCOUNT).on(UNIT_ACCOUNT.ID.eq(CHARGE.UNIT_ACCOUNT_ID))
                .join(COMMUNITY).on(COMMUNITY.ID.eq(UNIT_ACCOUNT.COMMUNITY_ID))
                .where(COMMUNITY.PROPERTY_ID.eq(propertyId), CHARGE.TYPE.eq(ChargeType.HOUSE_MONEY.name()),
                        CHARGE.DUE_DATE.between(from, to), let)
                .orderBy(CHARGE.DUE_DATE, CHARGE.ID)
                .fetch(r -> new OwnerStatementCalculator.HouseMoneyFact(r.value1(), r.value2(), r.value3(),
                        r.value4()));
    }

    /**
     * Paid bills of the property; for a WEG property only unit bills, since the community's costs reach the owners
     * through house money and the annual statement (decision 115).
     */
    List<BillFact> bills(long propertyId, LocalDate from, LocalDate to) {
        boolean community = dsl.fetchExists(COMMUNITY, COMMUNITY.PROPERTY_ID.eq(propertyId));
        return dsl.selectFrom(BILL)
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.PAID_DATE.between(from, to), community ? BILL.UNIT_ID.isNotNull() : DSL.trueCondition())
                .orderBy(BILL.PAID_DATE, BILL.ID)
                .fetch(r -> new BillFact(r.getId(), r.getPaidDate(), r.getUnitId(), r.getCostTypeId(),
                        r.getGrossAmount()));
    }

    /**
     * Open payments booked in the period on a bank account of the property (requirement 213): neither assigned to a
     * lease or unit account nor linked to a bill or payout. Accounts serving no property are left out, or every
     * stray payment would show in every statement.
     */
    List<OwnerStatementCalculator.OpenPaymentFact> openPayments(long propertyId, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.DIRECTION).from(PAYMENT)
                .where(PAYMENT.STATUS.eq(PaymentStatus.OPEN.name()), PAYMENT.LEASE_ID.isNull(),
                        PAYMENT.UNIT_ACCOUNT_ID.isNull(), PAYMENT.BOOKING_DATE.between(from, to),
                        PAYMENT.BANK_ACCOUNT_ID.in(DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID)
                                .from(MANAGED_BANK_ACCOUNT_PROPERTY)
                                .where(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID.eq(propertyId))))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new OwnerStatementCalculator.OpenPaymentFact(r.value1(), r.value2(), r.value3(),
                        PaymentDirection.valueOf(r.value4())));
    }

    /**
     * Recorded bills of the property without paid date, invoiced up to the end of the period, older ones included
     * (requirement 213); for a WEG property only unit bills, as for {@link #bills}.
     */
    List<OwnerStatementCalculator.UnpaidBillFact> unpaidBills(long propertyId, LocalDate to) {
        boolean community = dsl.fetchExists(COMMUNITY, COMMUNITY.PROPERTY_ID.eq(propertyId));
        return dsl.select(BILL.ID, BILL.INVOICE_DATE, BILL.GROSS_AMOUNT).from(BILL)
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.PAID_DATE.isNull(), BILL.INVOICE_DATE.le(to),
                        community ? BILL.UNIT_ID.isNotNull() : DSL.trueCondition())
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new OwnerStatementCalculator.UnpaidBillFact(r.value1(), r.value2(), r.value3()));
    }

    List<PayoutFact> payouts(long propertyId, LocalDate from, LocalDate to) {
        return dsl.select(OWNER_PAYOUT.PAYMENT_ID, PAYMENT.BOOKING_DATE, OWNER_PAYOUT.OWNER_CONTACT_ID, PAYMENT.AMOUNT)
                .from(OWNER_PAYOUT).join(PAYMENT).on(PAYMENT.ID.eq(OWNER_PAYOUT.PAYMENT_ID))
                .where(OWNER_PAYOUT.PROPERTY_ID.eq(propertyId), PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new PayoutFact(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** Start of the first finalized statement of the property; empty if none was finalized yet. */
    Optional<LocalDate> firstFinalStart(long propertyId) {
        return dsl.select(DSL.min(OWNER_STATEMENT.PERIOD_FROM)).from(OWNER_STATEMENT)
                .where(OWNER_STATEMENT.PROPERTY_ID.eq(propertyId), OWNER_STATEMENT.STATUS.eq(Status.FINAL.name()))
                .fetchOptional(Record1::value1);
    }

    /** What the finalized statements of the property reported. */
    List<Item> reportedItems(long propertyId) {
        return dsl.select(OWNER_STATEMENT_ITEM.SOURCE_TYPE, OWNER_STATEMENT_ITEM.SOURCE_ID,
                        OWNER_STATEMENT_ITEM.OWNER_CONTACT_ID, OWNER_STATEMENT_ITEM.AMOUNT)
                .from(OWNER_STATEMENT_ITEM).join(OWNER_STATEMENT)
                .on(OWNER_STATEMENT.ID.eq(OWNER_STATEMENT_ITEM.STATEMENT_ID))
                .where(OWNER_STATEMENT.PROPERTY_ID.eq(propertyId), OWNER_STATEMENT.STATUS.eq(Status.FINAL.name()))
                .fetch(r -> new Item(SourceType.valueOf(r.value1()), r.value2(), r.value3(), r.value4()));
    }

    /** Closing balances of the latest finalized statement before {@code from}, per owner. */
    Map<Long, BigDecimal> openingBalances(long propertyId, LocalDate from) {
        Map<Long, BigDecimal> balances = new HashMap<>();
        dsl.select(OWNER_STATEMENT.ID).from(OWNER_STATEMENT)
                .where(OWNER_STATEMENT.PROPERTY_ID.eq(propertyId), OWNER_STATEMENT.STATUS.eq(Status.FINAL.name()),
                        OWNER_STATEMENT.PERIOD_TO.lt(from))
                .orderBy(OWNER_STATEMENT.PERIOD_TO.desc()).limit(1)
                .fetchOptional(Record1::value1)
                .ifPresent(previous -> dsl.selectFrom(OWNER_STATEMENT_SHARE)
                        .where(OWNER_STATEMENT_SHARE.STATEMENT_ID.eq(previous))
                        .forEach(s -> balances.put(s.getOwnerContactId(), s.getClosingBalance())));
        return balances;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
