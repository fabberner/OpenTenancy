package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The security deposit of a lease. */
record Deposit(DepositType type, BigDecimal amount, String institute, String accountIban, LocalDate receivedDate,
        LocalDate returnedDate, BigDecimal returnedAmount, int instalments) {

    /** A deposit paid at once. */
    Deposit(DepositType type, BigDecimal amount, String institute, String accountIban, LocalDate receivedDate,
            LocalDate returnedDate, BigDecimal returnedAmount) {
        this(type, amount, institute, accountIban, receivedDate, returnedDate, returnedAmount, 1);
    }

    /** Cash and savings accounts are money paid by the tenant; guarantees and sureties are documents. */
    boolean money() {
        return type == DepositType.CASH || type == DepositType.SAVINGS_ACCOUNT;
    }

    @Override
    public String toString() {
        return "Deposit[type=" + type + ", redacted]";
    }
}
