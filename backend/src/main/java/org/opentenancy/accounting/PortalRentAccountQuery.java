package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.PAYMENT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.opentenancy.tenancy.RentComponentType;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rent account of a lease as the tenant portal shows it (requirement 027): charges due up to today and payments
 * assigned to the lease, with a running balance. Payments show date and amount only, not the sender's name, IBAN or
 * purpose (they can belong to someone else). Requires the tenant to be bound.
 */
@Component
public class PortalRentAccountQuery {

    private final DSLContext dsl;
    private final Clock clock;

    PortalRentAccountQuery(DSLContext dsl, Clock clock) {
        this.dsl = dsl;
        this.clock = clock;
    }

    public enum EntryKind {
        CHARGE,
        PAYMENT
    }

    /**
     * A line of the account; {@code amount} is positive for charges and payments alike, {@code balance} is what is
     * open after the line (negative is credit).
     */
    public record Entry(EntryKind kind, LocalDate date, ChargeType chargeType, RentComponentType rentComponentType,
            LocalDate periodFrom, LocalDate periodTo, String description, BigDecimal amount, BigDecimal balance) {
    }

    /** The account with its lines, newest first. */
    public record Account(BigDecimal charged, BigDecimal paid, BigDecimal balance, List<Entry> entries) {
    }

    @Transactional(readOnly = true)
    public Account account(long leaseId) {
        LocalDate today = LocalDate.now(clock);
        List<Entry> lines = new ArrayList<>();
        dsl.selectFrom(CHARGE).where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.DUE_DATE.le(today))
                .fetch()
                .forEach(c -> lines.add(new Entry(EntryKind.CHARGE, c.getDueDate(), ChargeType.valueOf(c.getType()),
                        c.getRentComponentType() == null ? null : RentComponentType.valueOf(c.getRentComponentType()),
                        c.getPeriodFrom(), c.getPeriodTo(), c.getDescription(), c.getAmount(), null)));
        dsl.select(PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT).from(PAYMENT)
                .where(PAYMENT.LEASE_ID.eq(leaseId), PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()))
                .fetch()
                .forEach(p -> lines.add(new Entry(EntryKind.PAYMENT, p.value1(), null, null, null, null, null,
                        p.value2(), null)));
        // Charges before payments of the same day, so the balance shows the payment settling the charge.
        lines.sort(Comparator.comparing(Entry::date).thenComparing(Entry::kind));
        BigDecimal charged = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        List<Entry> withBalance = new ArrayList<>(lines.size());
        for (Entry line : lines) {
            if (line.kind() == EntryKind.CHARGE) {
                charged = charged.add(line.amount());
            } else {
                paid = paid.add(line.amount());
            }
            withBalance.add(new Entry(line.kind(), line.date(), line.chargeType(), line.rentComponentType(),
                    line.periodFrom(), line.periodTo(), line.description(), line.amount(), charged.subtract(paid)));
        }
        return new Account(charged, paid, charged.subtract(paid), withBalance.reversed());
    }
}
