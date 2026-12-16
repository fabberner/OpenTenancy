package org.opentenancy.accounting;

import java.time.LocalDate;
import java.util.Optional;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.LegalArea;

/** The legal frame of utility statements per jurisdiction (requirement 064, ADR-033, decision 200). */
public interface UtilityStatementLaw {

    /**
     * Germany: statements must reach the tenants within twelve months after the period; later additional payments of
     * residential leases are excluded (§ 556 (3) BGB). The letter shows the labour costs of § 35a EStG.
     */
    UtilityStatementLaw GERMANY = new UtilityStatementLaw() {
        @Override
        public Optional<LocalDate> deadline(LocalDate periodTo) {
            return Optional.of(StatementSendingService.deadline(periodTo));
        }

        @Override
        public boolean laborCostSection() {
            return true;
        }
    };

    /** Framework: the calculation works, without deadline, exclusion or § 35a section. */
    UtilityStatementLaw FRAMEWORK = new UtilityStatementLaw() {
        @Override
        public Optional<LocalDate> deadline(LocalDate periodTo) {
            return Optional.empty();
        }

        @Override
        public boolean laborCostSection() {
            return false;
        }
    };

    /** The last day the statements must reach the tenants; empty where no legal deadline is known. */
    Optional<LocalDate> deadline(LocalDate periodTo);

    /** Whether statements have a legal deadline here at all. */
    default boolean hasDeadline() {
        return deadline(LocalDate.EPOCH).isPresent();
    }

    /** Whether the letter lists the labour costs for the income tax reduction (§ 35a EStG). */
    boolean laborCostSection();

    static UtilityStatementLaw of(Jurisdiction jurisdiction) {
        return jurisdiction.covers(LegalArea.UTILITY_STATEMENT) ? GERMANY : FRAMEWORK;
    }
}
