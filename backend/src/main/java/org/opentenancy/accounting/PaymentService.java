package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.accounting.Allocator.Allocation;
import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.accounting.PaymentMatcher.LeaseCandidate;
import org.opentenancy.accounting.PaymentRepository.Filter;
import org.opentenancy.accounting.PaymentRepository.ImportResult;
import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.logging.BusinessEvents;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Payments: bank statement import, matching, allocation to charges and credit (requirement 008). */
@Service
@Transactional
class PaymentService {

    static final String BANK_IMPORT = "BANK_IMPORT";
    static final String MANUAL = "MANUAL";

    static final String DIRECT_DEBIT = "DIRECT_DEBIT";
    /** A part of a payment split across several leases or unit accounts (requirement 214). */
    static final String SPLIT = "SPLIT";
    /** Return reasons after which the mandate is not used again: no mandate, disputed, account closed or blocked. */
    private static final java.util.Set<String> SUSPENDING_REASONS = java.util.Set.of("MD01", "MD06", "MD07", "AC04",
            "AC06", "AC13", "AG01");

    private final PaymentRepository payments;
    private final ManagedBankAccountRepository accounts;
    private final LeaseBillingQuery leases;
    private final DirectDebitRepository directDebits;
    private final ChargeRepository charges;
    private final Clock clock;

    PaymentService(PaymentRepository payments, ManagedBankAccountRepository accounts, LeaseBillingQuery leases,
            DirectDebitRepository directDebits, ChargeRepository charges, Clock clock) {
        this.payments = payments;
        this.accounts = accounts;
        this.leases = leases;
        this.directDebits = directDebits;
        this.charges = charges;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    PageResponse<Payment> list(Filter filter, PageQuery query) {
        return payments.list(filter, query);
    }

    @Transactional(readOnly = true)
    Payment get(long id) {
        return payments.find(id).orElseThrow(PaymentService::notFound);
    }

    /** Payments assigned to the lease (allocated and credit). */
    @Transactional(readOnly = true)
    BigDecimal assigned(long leaseId) {
        return payments.sumAssigned(leaseId);
    }

    /**
     * Imports a CAMT.053 (XML or ZIP) or CSV file of a recorded account: transactions already imported are skipped,
     * incoming payments of an unambiguous lease with a matching amount are allocated automatically.
     */
    ImportResult importStatement(long bankAccountId, String originalFileName, byte[] content) {
        ManagedBankAccount account = accounts.find(bankAccountId).orElseThrow(PaymentService::notFound);
        String fileName = originalFileName == null || originalFileName.isBlank() ? "statement"
                : originalFileName.substring(Math.max(originalFileName.lastIndexOf('/'),
                        originalFileName.lastIndexOf('\\')) + 1);
        String hash = sha256(content);
        if (payments.importExists(bankAccountId, hash)) {
            throw new ConflictException(ProblemCodes.STATEMENT_ALREADY_IMPORTED,
                    "This file has already been imported for the account.");
        }
        boolean csv = fileName.toLowerCase(Locale.ROOT).endsWith(".csv");
        List<StatementTransaction> transactions = parse(account, content, csv);

        long importId = payments.insertImport(bankAccountId, csv ? "CSV" : "CAMT053",
                fileName.length() > 255 ? fileName.substring(0, 255) : fileName, hash);
        List<LeaseCandidate> candidates = candidates(bankAccountId);
        int skipped = 0;
        int allocated = 0;
        int open = 0;
        for (StatementTransaction t : transactions) {
            boolean duplicate = t.bankReference() != null ? payments.referenceExists(bankAccountId, t.bankReference())
                    : payments.sameTransactionExists(bankAccountId, t);
            if (duplicate) {
                skipped++;
                continue;
            }
            long paymentId = payments.insert(bankAccountId, importId, t, BANK_IMPORT, null);
            // SEPA direct debits (requirement 181): collections, batch bookings and returned debits.
            if (directDebit(paymentId, t)) {
                if (t.direction() == PaymentDirection.IN) {
                    allocated++;
                    candidates = candidates(bankAccountId);
                }
                continue;
            }
            if (t.direction() != PaymentDirection.IN) {
                continue;
            }
            PaymentMatcher.Result match = PaymentMatcher.match(t.purpose(), t.counterpartyName(),
                    t.counterpartyIban(), t.amount(), candidates);
            if (match.automatic()) {
                assignAndAllocate(payments.find(paymentId).orElseThrow(), match.debtor(), null);
                candidates = candidates(bankAccountId);
                allocated++;
            } else {
                open++;
            }
        }
        BusinessEvents.paymentsImported(bankAccountId, importId, transactions.size(), allocated);
        return payments.finishImport(importId, transactions.size(), skipped, allocated, open);
    }

    @Transactional(readOnly = true)
    Map<Long, PaymentRepository.UnitAccountLabel> unitAccountLabels(java.util.Collection<Long> ids) {
        return payments.unitAccountLabels(ids);
    }

    /** The parts of split payments by original (requirement 214). */
    @Transactional(readOnly = true)
    Map<Long, List<Payment>> parts(java.util.Collection<Long> originalIds) {
        if (originalIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Payment>> parts = new HashMap<>();
        payments.parts(originalIds).forEach(p -> parts.computeIfAbsent(p.splitFromPaymentId(),
                k -> new ArrayList<>()).add(p));
        return parts;
    }

    /** The amounts of payments by ID. */
    @Transactional(readOnly = true)
    Map<Long, BigDecimal> amounts(java.util.Collection<Long> ids) {
        return ids.isEmpty() ? Map.of() : payments.amounts(ids);
    }

    /** Suggestions for an unallocated incoming payment. */
    @Transactional(readOnly = true)
    List<PaymentMatcher.Suggestion> suggestions(long paymentId) {
        Payment p = get(paymentId);
        return PaymentMatcher.match(p.purpose(), p.counterpartyName(), p.counterpartyIban(), p.amount(),
                candidates(p.bankAccountId())).suggestions();
    }

    /** Assigns an open incoming payment to a lease and allocates it to its open charges by the legal order. */
    Payment allocate(long paymentId, int version, long leaseId) {
        return allocate(paymentId, version, Debtor.lease(leaseId));
    }

    /** Assigns an open incoming payment to a lease or unit account and allocates it (ADR-020). */
    Payment allocate(long paymentId, int version, Debtor debtor) {
        payments.lock(paymentId);
        Payment p = get(paymentId);
        if (p.direction() != PaymentDirection.IN || p.status() != PaymentStatus.OPEN) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_OPEN, "Only open incoming payments can be allocated.");
        }
        if (p.version() != version) {
            throw new ConcurrentModificationException();
        }
        assignAndAllocate(p, debtor, version);
        return get(paymentId);
    }

    /**
     * Books a transaction of a direct debit (requirement 181, decision 514): a single collection by its end-to-end
     * reference goes to the mandate's debtor; a batch booking of a payment information block is split into one payment
     * per collection; a returned debit reopens the collected charges, books the bank fee as charge of the debtor and
     * marks the mandate. Returns false for other transactions.
     */
    private boolean directDebit(long paymentId, StatementTransaction t) {
        if (t.direction() == PaymentDirection.OUT && t.returnReason() != null && t.endToEndId() != null) {
            var line = directDebits.lineByEndToEnd(t.endToEndId());
            if (line.isEmpty() || line.get().status() == DirectDebitRepository.LineStatus.RETURNED) {
                return false;
            }
            returned(paymentId, t, line.get());
            return true;
        }
        if (t.direction() != PaymentDirection.IN) {
            return false;
        }
        if (t.endToEndId() != null) {
            var line = directDebits.lineByEndToEnd(t.endToEndId());
            if (line.isPresent() && line.get().status() == DirectDebitRepository.LineStatus.PLANNED
                    && line.get().amount().compareTo(t.amount()) == 0) {
                assignAndAllocate(payments.find(paymentId).orElseThrow(), line.get().debtor(), null, collectedCharges(line.get()));
                directDebits.collected(line.get().id(), paymentId);
                directDebits.paymentOfRun(paymentId, line.get().runId());
                return true;
            }
        }
        if (t.batchId() != null) {
            List<DirectDebitRepository.Line> block = directDebits.linesOfBlock(t.batchId()).stream()
                    .filter(l -> l.status() == DirectDebitRepository.LineStatus.PLANNED).toList();
            BigDecimal total = block.stream().map(DirectDebitRepository.Line::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (!block.isEmpty() && total.compareTo(t.amount()) == 0) {
                Payment batch = payments.find(paymentId).orElseThrow();
                payments.assign(paymentId, batch.version(), null, PaymentStatus.IGNORED);
                directDebits.paymentOfRun(paymentId, block.getFirst().runId());
                for (DirectDebitRepository.Line line : block) {
                    StatementTransaction part = new StatementTransaction(t.bookingDate(), t.valueDate(),
                            line.amount(), PaymentDirection.IN, line.debtorName(), null,
                            "SEPA " + line.mandateReference(), null, line.endToEndId(), null, null, t.batchId());
                    long partId = payments.insert(batch.bankAccountId(), null, part, DIRECT_DEBIT, null);
                    assignAndAllocate(payments.find(partId).orElseThrow(), line.debtor(), null, collectedCharges(line));
                    directDebits.collected(line.id(), partId);
                    directDebits.paymentOfRun(partId, line.runId());
                }
                return true;
            }
        }
        return false;
    }

    /**
     * The charges a collection pays first: those of the line, or – for a month planned before its charges existed –
     * the monthly charges of the run's month.
     */
    private List<Long> collectedCharges(DirectDebitRepository.Line line) {
        if (!line.chargeIds().isEmpty()) {
            return line.chargeIds();
        }
        YearMonth month = directDebits.run(line.runId()).map(r -> YearMonth.from(r.month())).orElse(null);
        return payments.openCharges(line.debtor()).stream()
                .filter(c -> DirectDebitService.MONTHLY.contains(c.type()) && month != null
                        && YearMonth.from(c.dueDate()).equals(month))
                .map(OpenCharge::chargeId).toList();
    }

    private void returned(long paymentId, StatementTransaction t, DirectDebitRepository.Line line) {
        directDebits.lineReturned(line.id(), t.returnReason());
        Payment back = payments.find(paymentId).orElseThrow();
        payments.assign(paymentId, back.version(), null, PaymentStatus.RETURNED);
        directDebits.paymentOfRun(paymentId, line.runId());
        if (line.paymentId() != null) {
            payments.find(line.paymentId()).ifPresent(collected -> {
                payments.deleteAllocations(collected.id());
                payments.assignDebtor(collected.id(), null, line.debtor(), PaymentStatus.RETURNED);
            });
        }
        BigDecimal fee = t.chargesAmount() != null ? t.chargesAmount()
                : t.amount().subtract(line.amount()).max(BigDecimal.ZERO);
        if (fee.signum() > 0) {
            LocalDate today = LocalDate.now(clock);
            String description = "Rücklastschrift " + t.returnReason() + " " + line.mandateReference();
            if (line.debtor().isLease()) {
                charges.insert(line.debtor().id(), ChargeType.RETURN_FEE, null, ChargeOrigin.MANUAL, today, today,
                        fee, today, description);
            } else {
                charges.insertUnitAccountCharge(line.debtor().id(), ChargeType.RETURN_FEE, today, fee, today,
                        description);
            }
        }
        directDebits.returned(line.mandateId(), t.returnReason(), SUSPENDING_REASONS.contains(t.returnReason()));
    }

    /** Undoes the allocation of an imported payment; it becomes open again. */
    Payment undo(long paymentId, int version) {
        payments.lock(paymentId);
        Payment p = get(paymentId);
        if (p.status() != PaymentStatus.ALLOCATED && p.status() != PaymentStatus.PARTIALLY_ALLOCATED) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED, "The payment is not allocated.");
        }
        if (MANUAL.equals(p.source())) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED,
                    "Manual payments are deleted instead of being unallocated.");
        }
        if (SPLIT.equals(p.source())) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED,
                    "The part of a split payment is undone with the split.");
        }
        if (p.direction() == PaymentDirection.OUT) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED,
                    "Outgoing payments are unlinked at their bill.");
        }
        payments.deleteAllocations(paymentId);
        if (!payments.assign(paymentId, version, null, PaymentStatus.OPEN)) {
            throw new ConcurrentModificationException();
        }
        return get(paymentId);
    }

    /** Marks an open payment as not rent-related, or takes the mark back. */
    Payment ignore(long paymentId, int version, boolean ignored) {
        payments.lock(paymentId);
        Payment p = get(paymentId);
        PaymentStatus expected = ignored ? PaymentStatus.OPEN : PaymentStatus.IGNORED;
        if (p.status() != expected) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_OPEN, "The payment cannot be changed like this.");
        }
        if (!payments.assign(paymentId, version, null, ignored ? PaymentStatus.IGNORED : PaymentStatus.OPEN)) {
            throw new ConcurrentModificationException();
        }
        return get(paymentId);
    }

    /** A payment entered by hand (e.g. cash) for a lease, allocated like an imported one. */
    Payment recordManual(long leaseId, LocalDate bookingDate, BigDecimal amount, String purpose) {
        return recordManual(Debtor.lease(leaseId), bookingDate, amount, purpose, null);
    }

    /**
     * A payment entered by hand for a lease or unit account, optionally on one of the recorded accounts (requirement
     * 115), which must be used for the debtor's property.
     */
    Payment recordManual(Debtor debtor, LocalDate bookingDate, BigDecimal amount, String purpose,
            Long bankAccountId) {
        if (bankAccountId != null && accounts.find(bankAccountId).isEmpty()) {
            throw new FieldValidationException("bankAccountId", "BankAccountExists");
        }
        StatementTransaction t = new StatementTransaction(bookingDate, bookingDate, amount, PaymentDirection.IN, null,
                null, purpose, null);
        long paymentId = payments.insert(bankAccountId, null, t, MANUAL, null);
        assignAndAllocate(payments.find(paymentId).orElseThrow(), debtor, null);
        return get(paymentId);
    }

    void deleteManual(long paymentId, int version) {
        payments.lock(paymentId);
        Payment p = get(paymentId);
        if (!MANUAL.equals(p.source())) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_MANUAL, "Imported payments cannot be deleted.");
        }
        if (!payments.delete(paymentId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * Allocates the credit of the lease (assigned payments not yet allocated to charges) to its open charges, e.g.
     * after new charges were generated.
     */
    void allocateCredit(long leaseId) {
        allocateCredit(Debtor.lease(leaseId));
    }

    /** Allocates the credit of a lease or unit account to its open charges. */
    void allocateCredit(Debtor debtor) {
        for (Payment p : payments.withCredit(debtor)) {
            List<OpenCharge> open = payments.openCharges(debtor);
            List<Allocation> allocations = Allocator.allocate(p.unallocated(), open);
            if (!allocations.isEmpty()) {
                payments.insertAllocations(p.id(), allocations);
                BigDecimal sum = allocations.stream().map(Allocation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                payments.assignDebtor(p.id(), null, debtor, sum.compareTo(p.unallocated()) == 0
                        ? PaymentStatus.ALLOCATED : PaymentStatus.PARTIALLY_ALLOCATED);
            }
        }
    }

    private void assignAndAllocate(Payment p, Debtor debtor, Integer version) {
        assignAndAllocate(p, debtor, version, List.of());
    }

    /**
     * Assigns the payment and allocates it, first to the given charges (a direct debit pays what it collected,
     * requirement 181), then by the usual order.
     */
    private void assignAndAllocate(Payment p, Debtor debtor, Integer version, List<Long> first) {
        if (debtor.isLease() && leases.lockActivated(debtor.id()).isEmpty()) {
            throw new FieldValidationException("leaseId", "LeaseActive");
        }
        if (!debtor.isLease() && !payments.unitAccountExists(debtor.id())) {
            throw new FieldValidationException("unitAccountId", "UnitAccountExists");
        }
        requireAccountForProperty(p.bankAccountId(), debtor);
        List<OpenCharge> open = payments.openCharges(debtor);
        List<Allocation> allocations = new ArrayList<>(Allocator.allocate(p.unallocated(),
                open.stream().filter(c -> first.contains(c.chargeId())).toList()));
        BigDecimal rest = p.unallocated().subtract(allocations.stream().map(Allocation::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        if (rest.signum() > 0) {
            allocations.addAll(Allocator.allocate(rest,
                    open.stream().filter(c -> !first.contains(c.chargeId())).toList()));
        }
        payments.insertAllocations(p.id(), allocations);
        BigDecimal sum = allocations.stream().map(Allocation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        PaymentStatus status = sum.compareTo(p.unallocated()) == 0 ? PaymentStatus.ALLOCATED
                : PaymentStatus.PARTIALLY_ALLOCATED;
        if (!payments.assignDebtor(p.id(), version, debtor, status)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * A payment on an account that is used for certain properties belongs to a lease or unit account of one of them
     * (requirement 115, decision 339); an account without properties is used for all.
     */
    private void requireAccountForProperty(Long bankAccountId, Debtor debtor) {
        if (bankAccountId == null) {
            return;
        }
        List<Long> allowed = accounts.propertyIds(bankAccountId);
        if (!allowed.isEmpty() && payments.propertyOf(debtor).filter(allowed::contains).isEmpty()) {
            throw new ConflictException(ProblemCodes.PAYMENT_PROPERTY_MISMATCH,
                    "The bank account is not used for the property of this lease or unit account.");
        }
    }

    /** The candidates for payments on the account: only those of its properties, if it has any. */
    private List<LeaseCandidate> candidates(Long bankAccountId) {
        List<LeaseCandidate> all = candidates();
        List<Long> allowed = bankAccountId == null ? List.of() : accounts.propertyIds(bankAccountId);
        if (allowed.isEmpty()) {
            return all;
        }
        Map<Long, Long> leaseProperties = payments.leaseProperties();
        Map<Long, Long> unitAccountProperties = payments.unitAccountProperties();
        return all.stream().filter(c -> allowed.contains(c.unitAccount()
                ? unitAccountProperties.get(c.leaseId()) : leaseProperties.get(c.leaseId()))).toList();
    }

    /** Activated leases with their open amount up to today, for matching. */
    private List<LeaseCandidate> candidates() {
        LocalDate today = LocalDate.now(clock);
        List<LeasePayer> payers = leases.payers();
        Map<Long, BigDecimal> openAmounts = new HashMap<>();
        for (LeasePayer payer : payers) {
            openAmounts.put(payer.leaseId(), payments.openCharges(payer.leaseId()).stream()
                    .filter(c -> !c.dueDate().isAfter(today)).map(OpenCharge::open)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        List<LeaseCandidate> candidates = new java.util.ArrayList<>(payers.stream().map(p -> new LeaseCandidate(
                p.leaseId(), p.reference(), p.tenantNames(), p.tenantIbans(), openAmounts.get(p.leaseId()),
                p.monthlyRent())).toList());
        for (PaymentRepository.UnitAccountPayer payer : payments.unitAccountPayers(today)) {
            BigDecimal open = payments.openCharges(Debtor.unitAccount(payer.unitAccountId())).stream()
                    .filter(c -> !c.dueDate().isAfter(today)).map(OpenCharge::open)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            candidates.add(new LeaseCandidate(payer.unitAccountId(), payer.reference(), payer.ownerNames(),
                    payer.ownerIbans(), open, payer.monthlyHouseMoney(), true));
        }
        return candidates;
    }

    private static List<StatementTransaction> parse(ManagedBankAccount account, byte[] content, boolean csv) {
        try {
            if (csv) {
                if (account.csvMapping() == null) {
                    throw new FieldValidationException("file", "CsvMappingMissing");
                }
                return CsvStatementParser.parse(content, account.csvMapping());
            }
            Camt053Parser.Statement statement = Camt053Parser.parse(content);
            if (statement.accountIban() != null
                    && !statement.accountIban().replace(" ", "").equalsIgnoreCase(account.iban())) {
                throw new FieldValidationException("file", "AccountMismatch");
            }
            return statement.transactions();
        } catch (IllegalArgumentException _) {
            throw new FieldValidationException("file", "StatementFormat");
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
