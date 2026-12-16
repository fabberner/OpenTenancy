package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.util.List;

import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Splitting one incoming payment across several leases or unit accounts by hand (requirement 214, L20; decisions
 * 605, 606). The bank transaction stays as it is with the status SPLIT; every part is a payment of its own (source
 * SPLIT) that is assigned to its debtor and allocated by the legal order like any assigned payment. Debtors see the
 * parts, the bank sees the original.
 */
@Service
@Transactional
class PaymentSplitService {

    static final int MIN_PARTS = 2;
    static final int MAX_PARTS = 10;

    private final PaymentRepository payments;
    private final PaymentService service;

    PaymentSplitService(PaymentRepository payments, PaymentService service) {
        this.payments = payments;
        this.service = service;
    }

    /** One part: a lease or a unit account and the amount it gets. */
    record Part(Debtor debtor, BigDecimal amount) {
    }

    /**
     * Splits an open incoming payment into 2 to 10 parts that add up to its amount exactly; each part is allocated
     * to its debtor (a part larger than what is open leaves credit, decision 29). Every debtor must belong to the
     * properties of the payment's account (requirement 115).
     */
    Payment split(long paymentId, int version, List<Part> parts) {
        payments.lock(paymentId);
        Payment original = payments.find(paymentId).orElseThrow(PaymentSplitService::notFound);
        if (original.direction() != PaymentDirection.IN || original.status() != PaymentStatus.OPEN) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_OPEN, "Only open incoming payments can be split.");
        }
        if (original.version() != version) {
            throw new ConcurrentModificationException();
        }
        if (parts.size() < MIN_PARTS || parts.size() > MAX_PARTS) {
            throw new FieldValidationException("parts", "TwoToTen");
        }
        BigDecimal sum = parts.stream().map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo(original.amount()) != 0) {
            throw new FieldValidationException("parts", "SumEqualsAmount");
        }
        if (!payments.assignDebtor(paymentId, version, null, PaymentStatus.SPLIT)) {
            throw new ConcurrentModificationException();
        }
        for (Part part : parts) {
            long partId = payments.insertPart(original, part.amount());
            Payment inserted = payments.find(partId).orElseThrow();
            service.allocate(partId, inserted.version(), part.debtor());
        }
        return payments.find(paymentId).orElseThrow();
    }

    /** Removes the parts with their allocations; the payment is open again and can be split or assigned anew. */
    Payment undo(long paymentId, int version) {
        payments.lock(paymentId);
        Payment original = payments.find(paymentId).orElseThrow(PaymentSplitService::notFound);
        if (original.status() != PaymentStatus.SPLIT) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED, "The payment is not split.");
        }
        if (original.version() != version) {
            throw new ConcurrentModificationException();
        }
        payments.deleteParts(paymentId);
        if (!payments.assignDebtor(paymentId, version, null, PaymentStatus.OPEN)) {
            throw new ConcurrentModificationException();
        }
        return payments.find(paymentId).orElseThrow();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
