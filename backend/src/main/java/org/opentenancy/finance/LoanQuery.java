package org.opentenancy.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.opentenancy.finance.LoanPlan.Line;
import org.opentenancy.finance.LoanRepository.Loan;
import org.opentenancy.finance.LoanRepository.PropertyShare;
import org.opentenancy.finance.LoanRepository.StoredEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules read of the loans (requirement 070): instalments for the finance report and the tax overview,
 * fixed interest ends for the tasks. Requires the tenant to be bound.
 */
@Component
public class LoanQuery {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final LoanRepository loans;

    LoanQuery(LoanRepository loans) {
        this.loans = loans;
    }

    /**
     * An instalment of a loan for one property: interest and repayment (including special repayments) by the
     * property's share, rounded to cents.
     */
    public record Instalment(long loanId, long propertyId, Long ownerContactId, LocalDate dueDate,
            BigDecimal interest, BigDecimal repayment, String label) {
    }

    /** Instalments due between the days of the loans of the properties. */
    @Transactional(readOnly = true)
    public List<Instalment> instalments(Collection<Long> propertyIds, LocalDate from, LocalDate to) {
        List<Instalment> result = new ArrayList<>();
        for (Loan loan : loans.list(null)) {
            List<PropertyShare> shares = loan.properties().stream()
                    .filter(p -> propertyIds.contains(p.propertyId())).toList();
            if (shares.isEmpty()) {
                continue;
            }
            List<Line> lines = LoanPlan.plan(loan.data().terms(), loans.events(loan.id()).stream()
                    .map(StoredEvent::event).toList());
            for (Line line : lines) {
                if (line.dueDate().isBefore(from) || line.dueDate().isAfter(to)) {
                    continue;
                }
                for (PropertyShare share : shares) {
                    result.add(new Instalment(loan.id(), share.propertyId(), loan.data().ownerContactId(),
                            line.dueDate(), part(line.interest(), share), part(line.repayment()
                                    .add(line.specialRepayment()), share), label(loan)));
                }
            }
        }
        return result;
    }

    private static BigDecimal part(BigDecimal amount, PropertyShare share) {
        return amount.multiply(share.sharePercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** The end of the fixed interest of a loan, for the task six months before (decision 235). */
    public record FixedInterestEnd(long loanId, String label, long propertyId, LocalDate fixedUntil) {
    }

    @Transactional(readOnly = true)
    public List<FixedInterestEnd> fixedInterestEnds() {
        return loans.list(null).stream()
                .filter(l -> l.data().fixedUntil() != null && !l.properties().isEmpty())
                .map(l -> new FixedInterestEnd(l.id(), label(l), l.properties().getFirst().propertyId(),
                        l.data().fixedUntil()))
                .toList();
    }

    private static String label(Loan loan) {
        String lender = loan.lenderName() == null ? "" : loan.lenderName();
        String number = loan.data().loanNumber() == null ? "" : " " + loan.data().loanNumber();
        String label = (lender + number).strip();
        return label.isEmpty() ? "#" + loan.id() : label;
    }
}
