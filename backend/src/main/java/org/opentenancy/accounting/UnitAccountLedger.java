package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charges and the account of WEG unit accounts (ADR-020, requirement 029) for the module {@code condominium}: house
 * money per month, special levies, settlement amounts and manual charges; payments are matched and allocated by the
 * payment functions of this module like rents. Requires the tenant to be bound.
 */
@Component
public class UnitAccountLedger {

    private final DSLContext dsl;
    private final PaymentService payments;
    private final Clock clock;

    UnitAccountLedger(DSLContext dsl, PaymentService payments, Clock clock) {
        this.dsl = dsl;
        this.payments = payments;
        this.clock = clock;
    }

    /** Kinds of charges on unit accounts. */
    public enum Kind {
        HOUSE_MONEY,
        SPECIAL_LEVY,
        SETTLEMENT,
        OTHER
    }

    /** The due date of the house money of a month: as for rents (decision 105), by the property's jurisdiction. */
    public static LocalDate houseMoneyDue(YearMonth month, Jurisdiction jurisdiction) {
        return RentDueLaw.of(jurisdiction).dueDate(month);
    }

    /**
     * The house money of a month; nothing happens if the unit account has it already (one per account and month).
     * Returns whether a charge was created.
     */
    @Transactional
    public boolean chargeHouseMoney(long unitAccountId, long budgetId, YearMonth month, BigDecimal amount,
            LocalDate due) {
        if (amount.signum() <= 0) {
            return false;
        }
        int inserted = dsl.insertInto(CHARGE)
                .set(CHARGE.UNIT_ACCOUNT_ID, unitAccountId)
                .set(CHARGE.TYPE, ChargeType.HOUSE_MONEY.name())
                .set(CHARGE.ORIGIN, ChargeOrigin.GENERATED.name())
                .set(CHARGE.PERIOD_FROM, month.atDay(1))
                .set(CHARGE.PERIOD_TO, month.atEndOfMonth())
                .set(CHARGE.AMOUNT, amount)
                .set(CHARGE.DUE_DATE, due)
                .set(CHARGE.BUDGET_ID, budgetId)
                .onConflictDoNothing()
                .execute();
        if (inserted == 1) {
            payments.allocateCredit(Debtor.unitAccount(unitAccountId));
        }
        return inserted == 1;
    }

    /** A special levy, settlement or other charge; credits (negative settlements) are allowed for settlements. */
    @Transactional
    public long charge(long unitAccountId, Kind kind, BigDecimal amount, LocalDate dueDate, LocalDate periodFrom,
            LocalDate periodTo, String description, Long specialLevyId) {
        long id = dsl.insertInto(CHARGE)
                .set(CHARGE.UNIT_ACCOUNT_ID, unitAccountId)
                .set(CHARGE.TYPE, kind.name())
                .set(CHARGE.ORIGIN, kind == Kind.OTHER ? ChargeOrigin.MANUAL.name() : ChargeOrigin.GENERATED.name())
                .set(CHARGE.PERIOD_FROM, periodFrom)
                .set(CHARGE.PERIOD_TO, periodTo)
                .set(CHARGE.AMOUNT, amount)
                .set(CHARGE.DUE_DATE, dueDate)
                .set(CHARGE.DESCRIPTION, description)
                .set(CHARGE.SPECIAL_LEVY_ID, specialLevyId)
                .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
        payments.allocateCredit(Debtor.unitAccount(unitAccountId));
        return id;
    }

    /** A line of the account; {@code balance} is what is open after the line (negative is credit). */
    public record Entry(boolean payment, LocalDate date, String type, LocalDate periodFrom, LocalDate periodTo,
            String description, BigDecimal amount, BigDecimal open, BigDecimal balance) {
    }

    /** Charges due up to today, payments and the balance, entries newest first. */
    public record Account(BigDecimal charged, BigDecimal paid, BigDecimal balance, List<Entry> entries) {
    }

    @Transactional(readOnly = true)
    public Account account(long unitAccountId) {
        LocalDate today = LocalDate.now(clock);
        var paid = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)));
        List<Entry> lines = new ArrayList<>();
        dsl.select(CHARGE.DUE_DATE, CHARGE.TYPE, CHARGE.PERIOD_FROM, CHARGE.PERIOD_TO, CHARGE.DESCRIPTION,
                        CHARGE.AMOUNT, paid)
                .from(CHARGE).where(CHARGE.UNIT_ACCOUNT_ID.eq(unitAccountId), CHARGE.DUE_DATE.le(today))
                .forEach(r -> lines.add(new Entry(false, r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value6().subtract(r.value7()), null)));
        dsl.select(PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.PURPOSE).from(PAYMENT)
                .where(PAYMENT.UNIT_ACCOUNT_ID.eq(unitAccountId), PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()))
                .forEach(r -> lines.add(new Entry(true, r.value1(), null, null, null, r.value3(), r.value2(), null,
                        null)));
        lines.sort(Comparator.comparing(Entry::date).thenComparing(Entry::payment));
        BigDecimal charged = BigDecimal.ZERO;
        BigDecimal paidSum = BigDecimal.ZERO;
        List<Entry> result = new ArrayList<>();
        for (Entry e : lines) {
            if (e.payment()) {
                paidSum = paidSum.add(e.amount());
            } else {
                charged = charged.add(e.amount());
            }
            result.add(new Entry(e.payment(), e.date(), e.type(), e.periodFrom(), e.periodTo(), e.description(),
                    e.amount(), e.open(), charged.subtract(paidSum)));
        }
        return new Account(charged, paidSum, charged.subtract(paidSum), result.reversed());
    }

    /** What is open on the unit account for charges due up to the day (advances, levies, settlements). */
    @Transactional(readOnly = true)
    public BigDecimal openUpTo(long unitAccountId, LocalDate day) {
        var paid = DSL.field(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)));
        return dsl.select(DSL.coalesce(DSL.sum(CHARGE.AMOUNT.minus(paid)), BigDecimal.ZERO)).from(CHARGE)
                .where(CHARGE.UNIT_ACCOUNT_ID.eq(unitAccountId), CHARGE.DUE_DATE.le(day))
                .fetchSingle().value1();
    }

    /** House money charged to the unit accounts of the community for months of the year (advances due, "Soll"). */
    @Transactional(readOnly = true)
    public BigDecimal houseMoneyDue(long unitAccountId, int year) {
        return dsl.select(DSL.coalesce(DSL.sum(CHARGE.AMOUNT), BigDecimal.ZERO)).from(CHARGE)
                .where(CHARGE.UNIT_ACCOUNT_ID.eq(unitAccountId), CHARGE.TYPE.eq(ChargeType.HOUSE_MONEY.name()),
                        DSL.year(CHARGE.PERIOD_FROM).eq(year))
                .fetchSingle().value1();
    }
}
