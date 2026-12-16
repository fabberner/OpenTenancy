package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;

/**
 * What the accounting module needs of an activated lease to generate its charges (requirement 007): period, rent
 * terms with their components and the agreed deposit.
 *
 * @param depositAmount empty without deposit
 * @param jurisdiction  of the lease's property (requirement 064): decides the default due dates
 * @param rentDue       the lease's own due date of the rent (requirement 066); empty for the default
 * @param depositInstalments the deposit is charged in 1-3 instalments (requirement 072)
 */
public record LeaseBilling(long leaseId, LocalDate startDate, LocalDate endDate, List<Term> terms,
        BigDecimal depositAmount, Jurisdiction jurisdiction, RentDueRule.Agreed rentDue, int depositInstalments) {

    public LeaseBilling {
        terms = List.copyOf(terms);
    }

    /** A deposit paid at once. */
    public LeaseBilling(long leaseId, LocalDate startDate, LocalDate endDate, List<Term> terms,
            BigDecimal depositAmount, Jurisdiction jurisdiction, RentDueRule.Agreed rentDue) {
        this(leaseId, startDate, endDate, terms, depositAmount, jurisdiction, rentDue, 1);
    }

    /** A lease of a property in Germany. */
    public LeaseBilling(long leaseId, LocalDate startDate, LocalDate endDate, List<Term> terms,
            BigDecimal depositAmount) {
        this(leaseId, startDate, endDate, terms, depositAmount, Jurisdiction.DE, null);
    }

    /** A lease without its own due date (the jurisdiction's default). */
    public LeaseBilling(long leaseId, LocalDate startDate, LocalDate endDate, List<Term> terms,
            BigDecimal depositAmount, Jurisdiction jurisdiction) {
        this(leaseId, startDate, endDate, terms, depositAmount, jurisdiction, null);
    }

    /** The rent from {@code validFrom} to {@code validTo} (both inclusive, empty = open). */
    public record Term(LocalDate validFrom, LocalDate validTo, List<RentComponent> components) {

        public Term {
            components = List.copyOf(components);
        }
    }
}
