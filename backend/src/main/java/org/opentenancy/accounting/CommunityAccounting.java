package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accounting figures of a WEG for its annual statement and asset report (module {@code condominium}, requirement
 * 030): bills with how they were paid, movements of the community bank accounts, house money due and paid, open
 * claims of unit accounts, allocation rules and heating per HeizkostenV. Requires the tenant to be bound.
 */
@Component
public class CommunityAccounting {

    private final DSLContext dsl;
    private final CostTypeRepository costTypes;
    private final StatementService statements;
    private final CostTypeService costTypeService;

    CommunityAccounting(DSLContext dsl, CostTypeRepository costTypes, StatementService statements,
            CostTypeService costTypeService) {
        this.dsl = dsl;
        this.costTypes = costTypes;
        this.statements = statements;
        this.costTypeService = costTypeService;
    }

    /** Keys a WEG resolution can set for a cost type (requirement 031). */
    public static final Set<String> COMMUNITY_KEYS = Set.of("CO_OWNERSHIP_SHARE", "UNITS", "AREA", "DIRECT");

    /**
     * A resolved key change (§ 16 (2) WEG): the cost type is allocated by the key from the date on, for all units.
     * Fails with a validation error if the property has a rule for the cost type from that date already.
     */
    @Transactional
    public void changeKey(long propertyId, long costTypeId, String key, LocalDate validFrom) {
        costTypeService.createRule(propertyId, new CostTypeService.RuleData(costTypeId, AllocationKey.valueOf(key),
                UnitScope.ALL, null, List.of(), validFrom));
    }

    /**
     * A recorded bill; {@code bankAccountId} is the account of the payment it is linked to (null if paid without a
     * linked payment or unpaid). Personal data: the vendor name is never logged.
     */
    public record Bill(long id, long costTypeId, String costTypeName, int costTypeOrder, Long unitId, Long reserveId,
            BigDecimal gross, BigDecimal apportionable, BigDecimal laborCost, LocalDate invoiceDate,
            String invoiceNumber, String vendorName, LocalDate paidDate, Long bankAccountId, Long documentId) {

        @Override
        public String toString() {
            return "Bill[id=" + id + ", costTypeId=" + costTypeId + ", gross=" + gross + "]";
        }
    }

    /** The allocation rule of a cost type from a date; {@code key} as in {@link AllocationKey}. */
    public record Rule(long costTypeId, String key, String meterType, LocalDate validFrom) {
    }

    /** Receipts and payments of a bank account in a period. */
    public record Movements(BigDecimal receipts, BigDecimal payments) {
    }

    /** House money due in a year and what was paid on it. */
    public record HouseMoney(BigDecimal due, BigDecimal paid) {
    }

    /**
     * Heating per HeizkostenV for the units as a whole: the cost types with the key HEATING_COSTS, their costs, the
     * gross share and labour costs per unit, warning codes of the calculation.
     */
    public record Heating(Set<Long> costTypeIds, BigDecimal total, BigDecimal laborCost, Map<Long, BigDecimal> shares,
            Map<Long, BigDecimal> laborShares, List<String> warnings) {
    }

    /** Recorded bills of the property invoiced up to {@code to} and not paid before {@code from}. */
    @Transactional(readOnly = true)
    public List<Bill> bills(long propertyId, LocalDate from, LocalDate to) {
        return dsl.select(BILL.ID, BILL.COST_TYPE_ID, COST_TYPE.NAME, COST_TYPE.SORT_ORDER, BILL.UNIT_ID,
                        BILL.RESERVE_ID, BILL.GROSS_AMOUNT, BILL.APPORTIONABLE_AMOUNT, BILL.LABOR_COST,
                        BILL.INVOICE_DATE, BILL.INVOICE_NUMBER, CONTACT.DISPLAY_NAME, BILL.PAID_DATE,
                        PAYMENT.BANK_ACCOUNT_ID, BILL.DOCUMENT_ID)
                .from(BILL)
                .join(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(BILL.VENDOR_CONTACT_ID))
                .leftJoin(PAYMENT).on(PAYMENT.ID.eq(BILL.PAYMENT_ID))
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.INVOICE_DATE.le(to), BILL.PAID_DATE.isNull().or(BILL.PAID_DATE.ge(from)))
                .orderBy(COST_TYPE.SORT_ORDER, BILL.COST_TYPE_ID, BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new Bill(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), r.value8(), r.value9(), r.value10(), r.value11(), r.value12(), r.value13(),
                        r.value14(), r.value15()));
    }

    /** Withdrawals from the reserve: bills paid from it up to the day (decision 109). */
    @Transactional(readOnly = true)
    public BigDecimal withdrawals(long reserveId, LocalDate from, LocalDate to) {
        return dsl.select(DSL.coalesce(DSL.sum(BILL.GROSS_AMOUNT), BigDecimal.ZERO)).from(BILL)
                .where(BILL.RESERVE_ID.eq(reserveId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.PAID_DATE.between(from, to))
                .fetchSingle().value1();
    }

    @Transactional(readOnly = true)
    public List<Rule> rules(long propertyId) {
        return costTypes.rules(propertyId).stream()
                .map(r -> new Rule(r.costTypeId(), r.key().name(), r.meterType(), r.validFrom())).toList();
    }

    /** Receipts and payments per bank account booked in the period (all payments, also ignored ones). */
    @Transactional(readOnly = true)
    public Map<Long, Movements> movements(Collection<Long> bankAccountIds, LocalDate from, LocalDate to) {
        Map<Long, Movements> result = new LinkedHashMap<>();
        bankAccountIds.forEach(id -> result.put(id, new Movements(BigDecimal.ZERO, BigDecimal.ZERO)));
        Field<BigDecimal> in = DSL.coalesce(DSL.sum(DSL.when(PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()),
                PAYMENT.AMOUNT)), BigDecimal.ZERO);
        Field<BigDecimal> out = DSL.coalesce(DSL.sum(DSL.when(PAYMENT.DIRECTION.eq(PaymentDirection.OUT.name()),
                PAYMENT.AMOUNT)), BigDecimal.ZERO);
        // The bank's view: a split payment counts once, by its original (requirement 214), not by its parts.
        dsl.select(PAYMENT.BANK_ACCOUNT_ID, in, out).from(PAYMENT)
                .where(PAYMENT.BANK_ACCOUNT_ID.in(bankAccountIds), PAYMENT.BOOKING_DATE.between(from, to),
                        PAYMENT.SPLIT_FROM_PAYMENT_ID.isNull())
                .groupBy(PAYMENT.BANK_ACCOUNT_ID)
                .forEach(r -> result.put(r.value1(), new Movements(r.value2(), r.value3())));
        return result;
    }

    /** A transaction of a community bank account (for the advisory board's audit). Personal data: never logged. */
    public record Transaction(long bankAccountId, LocalDate date, boolean incoming, BigDecimal amount,
            String counterparty, String purpose) {

        @Override
        public String toString() {
            return "Transaction[date=" + date + ", amount=" + amount + "]";
        }
    }

    /** Transactions of the bank accounts booked in the period, oldest first. */
    @Transactional(readOnly = true)
    public List<Transaction> transactions(Collection<Long> bankAccountIds, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.BANK_ACCOUNT_ID, PAYMENT.BOOKING_DATE, PAYMENT.DIRECTION, PAYMENT.AMOUNT,
                        PAYMENT.COUNTERPARTY_NAME, PAYMENT.PURPOSE)
                .from(PAYMENT)
                .where(PAYMENT.BANK_ACCOUNT_ID.in(bankAccountIds), PAYMENT.BOOKING_DATE.between(from, to),
                        PAYMENT.SPLIT_FROM_PAYMENT_ID.isNull())
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new Transaction(r.value1(), r.value2(), PaymentDirection.IN.name().equals(r.value3()),
                        r.value4(), r.value5(), r.value6()));
    }

    /** House money charged for months of the year and paid on it, per unit account. */
    @Transactional(readOnly = true)
    public Map<Long, HouseMoney> houseMoney(Collection<Long> unitAccountIds, int year) {
        Map<Long, HouseMoney> result = new LinkedHashMap<>();
        Field<BigDecimal> paid = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT),
                BigDecimal.ZERO)).from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)));
        dsl.select(CHARGE.UNIT_ACCOUNT_ID, DSL.sum(CHARGE.AMOUNT), DSL.sum(paid)).from(CHARGE)
                .where(CHARGE.UNIT_ACCOUNT_ID.in(unitAccountIds), CHARGE.TYPE.eq(ChargeType.HOUSE_MONEY.name()),
                        DSL.year(CHARGE.PERIOD_FROM).eq(year))
                .groupBy(CHARGE.UNIT_ACCOUNT_ID)
                .forEach(r -> result.put(r.value1(), new HouseMoney(r.value2(), r.value3())));
        return result;
    }

    /** What is open per unit account and charge type for charges due up to the day (only non-zero amounts). */
    @Transactional(readOnly = true)
    public Map<Long, Map<String, BigDecimal>> openClaims(Collection<Long> unitAccountIds, LocalDate day) {
        Map<Long, Map<String, BigDecimal>> result = new LinkedHashMap<>();
        Field<BigDecimal> paid = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT),
                BigDecimal.ZERO)).from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)
                        .and(DSL.exists(DSL.selectOne().from(PAYMENT).where(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID),
                                PAYMENT.BOOKING_DATE.le(day))))));
        Field<BigDecimal> open = DSL.sum(CHARGE.AMOUNT.minus(paid));
        dsl.select(CHARGE.UNIT_ACCOUNT_ID, CHARGE.TYPE, open).from(CHARGE)
                .where(CHARGE.UNIT_ACCOUNT_ID.in(unitAccountIds), CHARGE.DUE_DATE.le(day))
                .groupBy(CHARGE.UNIT_ACCOUNT_ID, CHARGE.TYPE)
                .orderBy(CHARGE.UNIT_ACCOUNT_ID, CHARGE.TYPE)
                .forEach(r -> {
                    if (r.value3().signum() != 0) {
                        result.computeIfAbsent(r.value1(), k -> new LinkedHashMap<>()).put(r.value2(), r.value3());
                    }
                });
        return result;
    }

    /** Heating per HeizkostenV for the period, one occupant per unit; empty without heating setup or costs. */
    @Transactional(readOnly = true)
    public Optional<Heating> heating(long propertyId, LocalDate from, LocalDate to) {
        return statements.heatingOfUnits(propertyId, from, to).map(h -> {
            Map<Long, BigDecimal> shares = new LinkedHashMap<>();
            Map<Long, BigDecimal> labor = new LinkedHashMap<>();
            h.result().shares().forEach(s -> {
                shares.merge(s.unitId(), s.gross(), BigDecimal::add);
                if (s.laborCost() != null) {
                    labor.merge(s.unitId(), s.laborCost(), BigDecimal::add);
                }
            });
            List<String> warnings = new ArrayList<>();
            h.warnings().forEach(w -> warnings.add(w.name()));
            h.result().warnings().forEach(w -> warnings.add(w.code().name()));
            return new Heating(Set.copyOf(h.costTypeIds()), h.costs().total(), h.costs().laborCost(), shares, labor,
                    List.copyOf(warnings));
        });
    }
}
