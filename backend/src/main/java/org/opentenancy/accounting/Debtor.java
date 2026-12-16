package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.PAYMENT;

import org.jooq.Condition;

/**
 * Who owes a charge and pays it (ADR-020): a lease (rent) or a unit account (WEG house money, special levies,
 * settlement amounts). Charges, payments and dunning notices reference exactly one of them.
 */
public record Debtor(Kind kind, long id) {

    public enum Kind {
        LEASE,
        UNIT_ACCOUNT
    }

    public static Debtor lease(long leaseId) {
        return new Debtor(Kind.LEASE, leaseId);
    }

    public static Debtor unitAccount(long unitAccountId) {
        return new Debtor(Kind.UNIT_ACCOUNT, unitAccountId);
    }

    boolean isLease() {
        return kind == Kind.LEASE;
    }

    Long leaseId() {
        return isLease() ? id : null;
    }

    Long unitAccountId() {
        return isLease() ? null : id;
    }

    Condition charges() {
        return isLease() ? CHARGE.LEASE_ID.eq(id) : CHARGE.UNIT_ACCOUNT_ID.eq(id);
    }

    Condition payments() {
        return isLease() ? PAYMENT.LEASE_ID.eq(id) : PAYMENT.UNIT_ACCOUNT_ID.eq(id);
    }
}
