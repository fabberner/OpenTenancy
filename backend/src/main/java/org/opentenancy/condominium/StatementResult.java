package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.condominium.CommunityStatementCalculator.LineResult;

/**
 * The stored calculation of a WEG annual statement (requirement 030): allocated lines with totals, the payments of
 * the year per cost type (cash basis), withdrawals from reserves, warnings and the asset report.
 */
record StatementResult(List<LineResult> lines, BigDecimal allocatedTotal, BigDecimal advancesDue,
        BigDecimal advancesPaid, BigDecimal settlement, List<Expense> expenses, List<Withdrawal> withdrawals,
        List<Warning> warnings, AssetReport assets) {

    /** {@code error}: the statement cannot be finalized (e.g. a bank difference). */
    record Warning(String code, boolean error, Long unitId, Long costTypeId, BigDecimal amount) {
    }

    /** Bills of a cost type paid in the year from the community accounts or without linked payment. */
    record Expense(long costTypeId, String costTypeName, BigDecimal amount, int bills) {
    }

    record Withdrawal(long reserveId, String reserveName, String costTypeName, LocalDate paidDate,
            BigDecimal amount) {
    }

    record ReserveRow(long reserveId, String name, BigDecimal opening, BigDecimal contributions,
            BigDecimal withdrawals, BigDecimal closing) {
    }

    record BankRow(long bankAccountId, String name, String iban, BigDecimal opening, BigDecimal receipts,
            BigDecimal payments, BigDecimal closing) {
    }

    /** Open claims of a unit account at the end of the year per charge type. */
    record ClaimRow(long unitAccountId, String reference, String unitName, Map<String, BigDecimal> open,
            BigDecimal total) {
    }

    /** A bill of the year not paid by its end. Personal data: the vendor name is never logged. */
    record LiabilityRow(String costTypeName, String vendorName, String invoiceNumber, LocalDate invoiceDate,
            BigDecimal amount) {

        @Override
        public String toString() {
            return "LiabilityRow[" + costTypeName + ", " + amount + "]";
        }
    }

    /** Vermögensbericht (§ 28 (4) WEG). */
    record AssetReport(List<ReserveRow> reserves, List<BankRow> bank, BigDecimal bankTotal, List<ClaimRow> claims,
            BigDecimal claimsTotal, List<LiabilityRow> liabilities, BigDecimal liabilitiesTotal) {
    }
}
