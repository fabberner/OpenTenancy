package org.opentenancy.accounting;

/** Kind of receivable (domain model, Charge). */
public enum ChargeType {
    RENT,
    DEPOSIT,
    STATEMENT_BALANCE,
    DUNNING_FEE,
    OTHER,
    /** WEG house money of a month on a unit account (requirement 029). */
    HOUSE_MONEY,
    /** WEG special levy (Sonderumlage). */
    SPECIAL_LEVY,
    /** WEG settlement amount of the annual statement (Abrechnungsspitze); negative for credits. */
    SETTLEMENT,
    /** The bank fee of a returned direct debit, charged on (requirement 181, decision 514). */
    RETURN_FEE
}
