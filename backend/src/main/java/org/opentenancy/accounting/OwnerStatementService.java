package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.accounting.OwnerPayoutRepository.Candidate;
import org.opentenancy.accounting.OwnerPayoutRepository.Fee;
import org.opentenancy.accounting.OwnerPayoutRepository.Payout;
import org.opentenancy.accounting.OwnerStatementCalculator.Input;
import org.opentenancy.accounting.OwnerStatementCalculator.Result;
import org.opentenancy.accounting.OwnerStatementRepository.LineView;
import org.opentenancy.accounting.OwnerStatementRepository.ShareView;
import org.opentenancy.accounting.OwnerStatementRepository.Statement;
import org.opentenancy.accounting.OwnerStatementRepository.Status;
import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Owner statements (requirement 023): created per property and period of whole months, calculated as draft, finalized
 * in the order of their periods; the letter with the owner report is stored with the owner and can be emailed.
 * Payouts and management fees are maintained here too.
 */
@Service
@Transactional
class OwnerStatementService {

    private final OwnerStatementRepository statements;
    private final OwnerPayoutRepository payouts;
    private final OwnerReportRepository reports;
    private final PaymentRepository payments;
    private final OwnerStatementLetters letters;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final Clock clock;

    OwnerStatementService(OwnerStatementRepository statements, OwnerPayoutRepository payouts,
            OwnerReportRepository reports, PaymentRepository payments, OwnerStatementLetters letters,
            DocumentArchive documents, EmailDispatch emails, CorrespondenceLanguages languages, Clock clock) {
        this.statements = statements;
        this.payouts = payouts;
        this.reports = reports;
        this.payments = payments;
        this.letters = letters;
        this.documents = documents;
        this.emails = emails;
        this.languages = languages;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    List<Statement> list(Long propertyId) {
        return statements.list(propertyId);
    }

    @Transactional(readOnly = true)
    Statement get(long id) {
        return statements.find(id).orElseThrow(OwnerStatementService::notFound);
    }

    @Transactional(readOnly = true)
    List<ShareView> shares(long id) {
        get(id);
        return statements.shares(id);
    }

    @Transactional(readOnly = true)
    List<LineView> lines(long id, long shareId) {
        return statements.lines(share(id, shareId).id());
    }

    /** Creates and calculates the statement; the period consists of whole months and overlaps no other one. */
    Statement create(long propertyId, LocalDate from, LocalDate to) {
        if (from.getDayOfMonth() != 1 || !to.equals(YearMonth.from(to).atEndOfMonth()) || from.isAfter(to)) {
            throw new FieldValidationException("periodTo", "WholeMonths");
        }
        if (YearMonth.from(from).plusMonths(12).isBefore(YearMonth.from(to).plusMonths(1))) {
            throw new FieldValidationException("periodTo", "AtMostOneYear");
        }
        statements.lockProperty(propertyId);
        if (statements.overlaps(propertyId, from, to)) {
            throw new ConflictException(ProblemCodes.OWNER_STATEMENT_OVERLAP,
                    "The property already has an owner statement for (part of) this period.");
        }
        long id = statements.insert(propertyId, from, to);
        return calculate(id);
    }

    /** Calculates a draft again from the current payments, bills, payouts and fees. */
    Statement calculate(long id) {
        Statement statement = draft(id);
        long property = statement.propertyId();
        LocalDate from = statement.periodFrom();
        LocalDate to = statement.periodTo();
        LocalDate before = from.minusDays(1);
        LocalDate earliest = statements.firstFinalStart(property).filter(start -> start.isBefore(from))
                .orElse(null);
        Result result = OwnerStatementCalculator.calculate(new Input(from, to, statements.ownerships(property),
                statements.units(property), statements.payments(property, from, to),
                statements.bills(property, from, to), statements.payouts(property, from, to),
                statements.fees(property), statements.openingBalances(property, from),
                earliest == null ? List.of() : statements.payments(property, earliest, before),
                earliest == null ? List.of() : statements.bills(property, earliest, before),
                earliest == null ? List.of() : statements.payouts(property, earliest, before),
                earliest == null ? List.of() : statements.reportedItems(property),
                statements.houseMoney(property, from, to), statements.openPayments(property, from, to),
                statements.unpaidBills(property, to)));
        statements.replaceShares(id, result.shares(), result.items());
        statements.saveResult(id, result.warnings(), clock.instant());
        return get(id);
    }

    /** Fixes the figures; statements of a property are finalized in the order of their periods. */
    Statement finalizeStatement(long id, int version) {
        Statement statement = draft(id);
        statements.lockProperty(statement.propertyId());
        if (statements.laterFinal(statement.propertyId(), statement.periodFrom())) {
            throw new ConflictException(ProblemCodes.OWNER_STATEMENT_ORDER,
                    "A later owner statement of the property is final already.");
        }
        if (statement.version() != version) {
            throw new ConcurrentModificationException();
        }
        calculate(id);
        if (!statements.finalizeStatement(id, version + 1, clock.instant())) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    void delete(long id, int version) {
        draft(id);
        if (!statements.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** The letter of a share: stored with the owner when first written. Final statements only. */
    byte[] letter(long id, long shareId) {
        Statement statement = finalStatement(id);
        ShareView share = share(id, shareId);
        if (share.documentId() != null) {
            return documents.readGenerated(share.documentId());
        }
        byte[] pdf = render(statement, share);
        long documentId = documents.storeForContact(share.ownerId(), letters.fileName(statement, share), pdf,
                DocumentCategory.STATEMENT, letters.description(statement));
        statements.setDocument(share.id(), documentId);
        return pdf;
    }

    /** All letters of the statement in one PDF for printing. */
    byte[] letters(long id) {
        finalStatement(id);
        List<byte[]> pdfs = new ArrayList<>();
        for (ShareView share : statements.shares(id)) {
            pdfs.add(letter(id, share.id()));
        }
        if (pdfs.isEmpty()) {
            throw new ConflictException(ProblemCodes.OWNER_STATEMENT_EMPTY, "The statement has no owners.");
        }
        return PdfRenderer.merge(pdfs);
    }

    /** Emails the letter to the owner and records the sending date. */
    ShareView email(long id, long shareId) {
        Statement statement = finalStatement(id);
        letter(id, shareId);
        ShareView share = share(id, shareId);
        DocumentLanguage.call(languages.forContact(share.ownerId()), () -> emails.toContact(
                EmailSource.OWNER_STATEMENT, share.id(), share.ownerId(), letters.emailSubject(statement),
                letters.emailText(statement), List.of(share.documentId())));
        statements.setSent(share.id(), share.version(), LocalDate.now(clock));
        return share(id, shareId);
    }

    /** Records that the letter was sent by post. */
    ShareView recordSending(long id, long shareId, int version, LocalDate date) {
        finalStatement(id);
        share(id, shareId);
        if (!statements.setSent(shareId, version, date)) {
            throw new ConcurrentModificationException();
        }
        return share(id, shareId);
    }

    // Payouts (decision 77)

    @Transactional(readOnly = true)
    List<Payout> payouts(long propertyId) {
        return payouts.list(propertyId);
    }

    @Transactional(readOnly = true)
    List<Candidate> payoutCandidates(long propertyId) {
        return payouts.candidates(propertyId);
    }

    Payout linkPayout(long paymentId, long ownerContactId, long propertyId) {
        payments.lock(paymentId);
        Payment payment = payments.find(paymentId)
                .orElseThrow(() -> new FieldValidationException("paymentId", "PaymentExists"));
        if (payment.direction() != PaymentDirection.OUT || payment.status() != PaymentStatus.OPEN) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_OPEN,
                    "Only open outgoing payments can be payouts to owners.");
        }
        if (!payouts.isOwner(propertyId, ownerContactId)) {
            throw new FieldValidationException("ownerContactId", "OwnerOfProperty");
        }
        long id = payouts.insert(paymentId, ownerContactId, propertyId);
        payments.assign(paymentId, null, null, PaymentStatus.ALLOCATED);
        return payouts.find(id).orElseThrow();
    }

    void unlinkPayout(long id) {
        Payout payout = payouts.find(id).orElseThrow(OwnerStatementService::notFound);
        payments.lock(payout.paymentId());
        payouts.delete(id);
        payments.assign(payout.paymentId(), null, null, PaymentStatus.OPEN);
    }

    // Management fees (decision 78)

    @Transactional(readOnly = true)
    List<Fee> fees(long propertyId) {
        return payouts.fees(propertyId);
    }

    List<Fee> saveFee(long propertyId, String unitType, BigDecimal amount, LocalDate validFrom) {
        payouts.saveFee(propertyId, unitType, amount, validFrom.withDayOfMonth(1));
        return payouts.fees(propertyId);
    }

    void deleteFee(long propertyId, long id, int version) {
        if (!payouts.deleteFee(propertyId, id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private byte[] render(Statement statement, ShareView share) {
        LocalDate today = LocalDate.now(clock);
        OwnerStatementLetters.Letter letter = new OwnerStatementLetters.Letter(statement, share,
                statements.lines(share.id()), reports.addresses(statement.propertyId(), share.ownerId()),
                reports.report(statement.propertyId(), today, statement.periodFrom(), statement.periodTo()), today);
        return DocumentLanguage.call(languages.forContact(share.ownerId()), () -> letters.render(letter));
    }

    private Statement draft(long id) {
        Statement statement = get(id);
        if (statement.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.OWNER_STATEMENT_FINAL, "Final owner statements cannot change.");
        }
        return statement;
    }

    private Statement finalStatement(long id) {
        Statement statement = get(id);
        if (statement.status() != Status.FINAL) {
            throw new ConflictException(ProblemCodes.OWNER_STATEMENT_NOT_FINAL,
                    "Letters are written for final owner statements only.");
        }
        return statement;
    }

    private ShareView share(long id, long shareId) {
        return statements.share(id, shareId).orElseThrow(OwnerStatementService::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
