package org.opentenancy.finance;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.finance.LoanPlan.Line;
import org.opentenancy.finance.LoanPlan.Year;
import org.opentenancy.finance.LoanRepository.LinkedPayment;
import org.opentenancy.finance.LoanRepository.Loan;
import org.opentenancy.finance.LoanRepository.LoanData;
import org.opentenancy.finance.LoanRepository.PaymentCandidate;
import org.opentenancy.finance.LoanRepository.PropertyShare;
import org.opentenancy.finance.LoanRepository.StoredEvent;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Loans with their plan, events and payments (requirement 070, decisions 235, 236). */
@Service
@Transactional
class LoanService {

    /** Instalments without a bank payment are flagged after these days. */
    static final int PAYMENT_GRACE_DAYS = 10;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final LoanRepository loans;
    private final Clock clock;

    LoanService(LoanRepository loans, Clock clock) {
        this.loans = loans;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * What the plan says about the future (requirement 214, L33): the debt when the fixed interest ends (null without
     * "Fixed interest until") and whether an annuity is never repaid because the instalment does not cover the
     * interest.
     */
    record Outlook(BigDecimal debtAtFixedInterestEnd, boolean neverRepaid) {
    }

    record LoanSummary(Loan loan, Outlook outlook) {
    }

    @Transactional(readOnly = true)
    List<LoanSummary> list(Long propertyId) {
        return loans.list(propertyId).stream().map(loan -> new LoanSummary(loan, outlook(loan, plan(loan))))
                .toList();
    }

    private List<Line> plan(Loan loan) {
        return LoanPlan.plan(loan.data().terms(), loans.events(loan.id()).stream().map(StoredEvent::event).toList());
    }

    static Outlook outlook(Loan loan, List<Line> lines) {
        LoanData data = loan.data();
        BigDecimal debtAtEnd = data.fixedUntil() == null ? null
                : LoanPlan.debtAt(data.terms(), lines, data.fixedUntil());
        boolean neverRepaid = data.type() == LoanPlan.Type.ANNUITY && !LoanPlan.repaid(lines);
        return new Outlook(debtAtEnd, neverRepaid);
    }

    @Transactional(readOnly = true)
    Loan get(long id) {
        return loans.find(id).orElseThrow(LoanService::notFound);
    }

    /** One line of the plan with the bank payment assigned to it, if any. */
    record PlanLine(Line line, LinkedPayment payment, boolean paymentMissing) {
    }

    record LoanDetails(Loan loan, List<StoredEvent> events, List<PlanLine> plan, List<Year> years,
            BigDecimal currentDebt, Outlook outlook) {
    }

    @Transactional(readOnly = true)
    LoanDetails details(long id) {
        Loan loan = get(id);
        List<StoredEvent> events = loans.events(id);
        List<Line> lines = LoanPlan.plan(loan.data().terms(), events.stream().map(StoredEvent::event).toList());
        List<LinkedPayment> payments = loans.payments(id);
        LocalDate today = today();
        List<PlanLine> plan = lines.stream().map(l -> {
            LinkedPayment payment = payments.stream().filter(p -> p.dueDate().equals(l.dueDate())).findFirst()
                    .orElse(null);
            boolean missing = payment == null && l.payment().signum() > 0
                    && l.dueDate().plusDays(PAYMENT_GRACE_DAYS).isBefore(today);
            return new PlanLine(l, payment, missing);
        }).toList();
        BigDecimal debt = lines.stream().filter(l -> !l.dueDate().isAfter(today)).reduce((a, b) -> b)
                .map(Line::remainingDebt).orElse(loan.data().principal());
        return new LoanDetails(loan, events, plan, LoanPlan.years(loan.data().terms(), lines), debt,
                outlook(loan, lines));
    }

    long create(LoanData data, List<PropertyShare> properties) {
        validate(data, properties);
        long id = loans.insert(data);
        loans.replaceProperties(id, properties);
        return id;
    }

    void update(long id, int version, LoanData data, List<PropertyShare> properties) {
        get(id);
        validate(data, properties);
        if (!loans.update(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        loans.replaceProperties(id, properties);
    }

    void delete(long id, int version) {
        get(id);
        if (!loans.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    void addEvent(long loanId, LoanPlan.Event event) {
        Loan loan = get(loanId);
        if (event.date().isBefore(loan.data().payoutDate())) {
            throw new FieldValidationException("date", "BeforePayout");
        }
        requireValue(event);
        if (event.type() == LoanPlan.EventType.SPECIAL_REPAYMENT) {
            List<Line> before = LoanPlan.plan(loan.data().terms(), loans.events(loanId).stream()
                    .map(StoredEvent::event).toList());
            BigDecimal debt = before.stream().filter(l -> !l.dueDate().isAfter(event.date())).reduce((a, b) -> b)
                    .map(Line::remainingDebt).orElse(loan.data().principal());
            if (event.amount().compareTo(debt) > 0) {
                throw new FieldValidationException("amount", "AboveDebt");
            }
        }
        loans.insertEvent(loanId, event);
    }

    /** Each kind of change needs its value: the new interest rate, or an amount (a repayment more than zero). */
    private static void requireValue(LoanPlan.Event event) {
        if (event.type() == LoanPlan.EventType.RATE_CHANGE) {
            if (event.interestRate() == null) {
                throw new FieldValidationException("interestRate", "NotNull");
            }
        } else if (event.amount() == null) {
            throw new FieldValidationException("amount", "NotNull");
        } else if (event.type() == LoanPlan.EventType.SPECIAL_REPAYMENT && event.amount().signum() == 0) {
            throw new FieldValidationException("amount", "Positive");
        }
    }

    void deleteEvent(long loanId, long eventId, int version) {
        get(loanId);
        if (!loans.deleteEvent(loanId, eventId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Outgoing bank payments with the amount of the instalment around its due date. */
    @Transactional(readOnly = true)
    List<PaymentCandidate> suggestions(long loanId, LocalDate dueDate) {
        Line line = line(loanId, dueDate);
        return loans.outgoingPayments(line.payment(), dueDate.minusDays(PAYMENT_GRACE_DAYS),
                dueDate.plusDays(PAYMENT_GRACE_DAYS));
    }

    void linkPayment(long loanId, LocalDate dueDate, long paymentId) {
        line(loanId, dueDate);
        if (!loans.outgoingPaymentExists(paymentId)) {
            throw new FieldValidationException("paymentId", "OutgoingPayment");
        }
        loans.linkPayment(loanId, dueDate, paymentId);
    }

    void unlinkPayment(long loanId, LocalDate dueDate) {
        get(loanId);
        loans.unlinkPayment(loanId, dueDate);
    }

    private Line line(long loanId, LocalDate dueDate) {
        return details(loanId).plan().stream().map(PlanLine::line).filter(l -> l.dueDate().equals(dueDate))
                .findFirst().orElseThrow(() -> new FieldValidationException("dueDate", "NoInstalment"));
    }

    private void validate(LoanData data, List<PropertyShare> properties) {
        switch (data.type()) {
            case ANNUITY -> require(data.instalment() != null, "instalment");
            case REPAYMENT -> require(data.repayment() != null, "repayment");
            case BULLET -> require(data.endDate() != null, "endDate");
        }
        if (!data.firstInstalmentDate().isAfter(data.payoutDate())) {
            throw new FieldValidationException("firstInstalmentDate", "AfterPayout");
        }
        if (data.endDate() != null && !data.endDate().isAfter(data.payoutDate())) {
            throw new FieldValidationException("endDate", "AfterPayout");
        }
        if (data.type() == LoanPlan.Type.ANNUITY) {
            BigDecimal firstInterest = LoanPlan.interest(data.principal(), data.interestRate(), data.payoutDate(),
                    data.firstInstalmentDate());
            if (data.instalment().compareTo(firstInterest) <= 0) {
                // An instalment that does not even pay the interest never repays the loan.
                throw new FieldValidationException("instalment", "BelowInterest");
            }
        }
        if (properties.isEmpty()) {
            throw new FieldValidationException("properties", "NotEmpty");
        }
        BigDecimal sum = properties.stream().map(PropertyShare::sharePercent).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        if (sum.compareTo(HUNDRED) != 0) {
            throw new FieldValidationException("properties", "SharesSum100");
        }
        for (PropertyShare share : properties) {
            if (!loans.propertyExists(share.propertyId())) {
                throw new FieldValidationException("properties", "PropertyExists");
            }
        }
        if (data.lenderContactId() != null && !loans.contactExists(data.lenderContactId())) {
            throw new FieldValidationException("lenderContactId", "ContactExists");
        }
        if (data.ownerContactId() != null && !loans.contactExists(data.ownerContactId())) {
            throw new FieldValidationException("ownerContactId", "ContactExists");
        }
    }

    private static void require(boolean condition, String field) {
        if (!condition) {
            throw new FieldValidationException(field, "NotNull");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
