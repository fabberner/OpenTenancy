package org.opentenancy.tenancy;

/** One line of the rent; only the prepayments are settled in the utility statement. */
public enum RentComponentType {
    BASE_RENT,
    UTILITY_PREPAYMENT,
    HEATING_PREPAYMENT,
    UTILITY_FLAT_RATE,
    PARKING,
    FURNITURE_SURCHARGE,
    SUBLETTING_SURCHARGE,
    OTHER
}
