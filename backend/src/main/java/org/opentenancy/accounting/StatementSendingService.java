package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.accounting.StatementRepository.DeadlineRow;
import org.opentenancy.accounting.StatementRepository.LetterContext;
import org.opentenancy.accounting.StatementRepository.Run;
import org.opentenancy.accounting.StatementRepository.RunStatus;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDeliveries;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.logging.BusinessEvents;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import org.opentenancy.tenancy.PrepaymentAdjustment;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Letters, sending and corrections of utility statements, and the deadline overview (requirement 016, decisions
 * 44, 45, 47, 48).
 */
@Service
@Transactional
class StatementSendingService {

    /** An additional payment is due 30 days after sending (decision 44). */
    static final int PAYMENT_DAYS = 30;
    /** Statements must reach the tenants within twelve months after the period (§ 556 (3) BGB). */
    static final int DEADLINE_MONTHS = 12;
    /** The overview warns three months before the deadline (decision 48). */
    static final int WARNING_MONTHS = 3;

    private final StatementRepository statements;
    private final StatementService runs;
    private final StatementLetters letters;
    private final DocumentArchive documents;
    private final LeaseBillingQuery leases;
    private final ManagedBankAccountRepository accounts;
    private final ChargeRepository charges;
    private final PaymentService payments;
    private final PrepaymentAdjustment prepayments;
    private final EmailDispatch emails;
    private final EmailDeliveries deliveries;
    private final CorrespondenceLanguages languages;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The workflow touches all of these; a facade would only hide them.
    StatementSendingService(StatementRepository statements, StatementService runs, StatementLetters letters,
            DocumentArchive documents, LeaseBillingQuery leases, ManagedBankAccountRepository accounts,
            ChargeRepository charges, PaymentService payments, PrepaymentAdjustment prepayments, EmailDispatch emails,
            EmailDeliveries deliveries, CorrespondenceLanguages languages, ApplicationEventPublisher events, Jurisdictions jurisdictions,
            Clock clock) {
        this.statements = statements;
        this.runs = runs;
        this.letters = letters;
        this.documents = documents;
        this.leases = leases;
        this.accounts = accounts;
        this.charges = charges;
        this.payments = payments;
        this.prepayments = prepayments;
        this.emails = emails;
        this.deliveries = deliveries;
        this.languages = languages;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    enum DeadlineState {
        /** All statements of the period have been sent and none of their emails failed (requirement 209). */
        DONE,
        OPEN,
        /** Less than three months to the deadline. */
        DUE_SOON,
        MISSED
    }

    /** The statement period of a property that is due next, with its run (if any) and state. */
    record Deadline(long propertyId, String propertyName, LocalDate periodFrom, LocalDate periodTo,
            LocalDate deadline, Long runId, RunStatus runStatus, int statements, int sent, int undelivered,
            DeadlineState state) {
    }

    /** Writes the letter (again) and stores it as document of the lease. */
    StatementRow letter(long statementId) {
        StatementRow statement = sendable(statementId);
        LocalDate date = statement.sentDate() != null ? statement.sentDate() : LocalDate.now(clock);
        return writeLetter(statement, date);
    }

    /**
     * The letters of all statements to be sent, as one PDF for printing; missing letters are written first. Broken
     * templates stop it before the first letter (requirement 217).
     */
    byte[] letters(long runId) {
        Run run = finalRun(runId);
        letters.requireUsable(false);
        List<byte[]> files = new ArrayList<>();
        for (StatementRow statement : withLetter(run.id())) {
            StatementRow written = statement.documentId() == null ? letter(statement.id()) : statement;
            files.add(documents.read(written.documentId()));
        }
        return files.isEmpty() ? new byte[0] : DunningService.merge(files);
    }

    /** The statements of a run that get a letter: those of leases with prepayments that are not corrected. */
    List<StatementRow> withLetter(long runId) {
        return statements.statements(runId).stream()
                .filter(s -> s.leaseId() != null && s.billed() && !"CORRECTED".equals(s.status())).toList();
    }

    /** The language of the letters to the lease: that of its first tenant (requirement 057). */
    Language letterLanguage(long leaseId) {
        return languages.forLease(leaseId);
    }

    byte[] letterContent(long statementId) {
        StatementRow statement = statements.statement(statementId).orElseThrow(StatementSendingService::notFound);
        StatementRow written = statement.documentId() == null ? letter(statementId) : statement;
        return documents.read(written.documentId());
    }

    /**
     * Records the sending: the balance becomes a charge due 30 days later (a credit a negative charge), the accepted
     * prepayment a rent term from the month after next. After the deadline an additional payment of a residential
     * lease is not charged (§ 556 (3) BGB); for corrections only the difference to the replaced statement counts.
     */
    StatementRow send(long statementId, int version, LocalDate sentDate) {
        statements.lockStatement(statementId);
        StatementRow statement = sendable(statementId);
        if (!"DRAFT".equals(statement.status())) {
            throw new ConflictException(ProblemCodes.STATEMENT_NOT_DRAFT, "The statement has already been sent.");
        }
        if (statement.version() != version) {
            throw new ConcurrentModificationException();
        }
        Run run = runs.get(statement.runId());
        LetterContext context = statements.letterContext(statement.leaseId()).orElseThrow();
        boolean missed = law(run.propertyId()).deadline(run.periodTo()).map(sentDate::isAfter).orElse(false);
        StatementRow previous = statement.correctsStatementId() == null ? null
                : statements.statement(statement.correctsStatementId()).orElseThrow();
        BigDecimal amount = previous == null ? statement.balance() : statement.balance().subtract(previous.balance());
        boolean residential = "RESIDENTIAL".equals(context.usage());
        boolean claimable = !(missed && residential && amount.signum() > 0);
        Long chargeId = null;
        if (amount.signum() != 0 && claimable) {
            String description = "Nebenkostenabrechnung " + run.periodFrom().getYear()
                    + (previous == null ? "" : " – Korrektur " + statement.statementVersion());
            chargeId = charges.insert(statement.leaseId(), ChargeType.STATEMENT_BALANCE, null,
                    previous == null ? ChargeOrigin.GENERATED : ChargeOrigin.CORRECTION, statement.periodFrom(),
                    statement.periodTo(), amount, sentDate.plusDays(PAYMENT_DAYS), description);
        }
        if (!statements.markSent(statementId, version, sentDate, chargeId, missed)) {
            throw new ConcurrentModificationException();
        }
        if (previous != null) {
            statements.markCorrected(previous.id());
        }
        BusinessEvents.statementSent(statementId, run.id());
        StatementRow sent = statements.statement(statementId).orElseThrow();
        writeLetter(sent, sentDate);
        if (statement.acceptedPrepayment() != null) {
            prepayments.adjust(statement.leaseId(), sentDate.plusMonths(2).withDayOfMonth(1),
                    statement.acceptedPrepayment());
        }
        payments.allocateCredit(statement.leaseId());
        // The last statement of the run sent completes the "send" step of the process (requirement 062).
        if (runs.statements(run.id()).stream().noneMatch(s -> "DRAFT".equals(s.status()))) {
            events.publishEvent(ProcessSignal.property("STATEMENT_RUN", "send", run.propertyId(), "STATEMENT_RUN",
                    run.id()));
        }
        return statements.statement(statementId).orElseThrow();
    }

    /** An emailed statement and the tenants who got no email (they need the letter by post). */
    record Emailed(StatementRow statement, List<String> withoutEmail) {
    }

    /**
     * Emails the letter to all current tenants of the lease (decision 62; text form suffices, § 556 (3) BGB). A draft
     * is sent first with today as sending date, so the date of the email is the sending date. Without any tenant
     * email address nothing happens ({@code NO_EMAIL_ADDRESS}).
     */
    Emailed email(long statementId, int version) {
        StatementRow statement = sendable(statementId);
        if ("DRAFT".equals(statement.status())) {
            statement = send(statementId, version, LocalDate.now(clock));
        } else if (statement.version() != version) {
            throw new ConcurrentModificationException();
        }
        if (statement.documentId() == null) {
            statement = letter(statementId);
        }
        String year = String.valueOf(statement.periodFrom().getYear());
        long leaseId = statement.leaseId();
        long documentId = statement.documentId();
        EmailDispatch.Queued queued = DocumentLanguage.call(languages.forLease(leaseId), () -> emails.toLease(
                EmailSource.STATEMENT, statementId, leaseId, letters.emailSubject(year), letters.emailText(year),
                List.of(documentId)));
        BusinessEvents.statementEmailed(statementId, queued.withoutEmail().size());
        return new Emailed(statement, queued.withoutEmail());
    }

    /**
     * Records that the letter of a sent statement went by post, after its email was not delivered (requirement 209,
     * decision 592). The sending date and the charge stay: the letter names them.
     */
    StatementRow posted(long statementId, int version, LocalDate postedDate) {
        statements.lockStatement(statementId);
        StatementRow statement = sendable(statementId);
        if ("DRAFT".equals(statement.status())) {
            throw new ConflictException(ProblemCodes.STATEMENT_NOT_SENT, "The statement has not been sent yet.");
        }
        if (postedDate.isBefore(statement.sentDate()) || postedDate.isAfter(LocalDate.now(clock))) {
            throw new FieldValidationException("postedDate", postedDate.isAfter(LocalDate.now(clock)) ? "PastOrPresent"
                    : "NotBeforeSending");
        }
        if (!statements.markPosted(statementId, version, postedDate)) {
            throw new ConcurrentModificationException();
        }
        return statements.statement(statementId).orElseThrow();
    }

    /** The statements whose email was not delivered; letters sent by post have none. */
    @Transactional(readOnly = true)
    Set<Long> undelivered(Collection<Long> statementIds) {
        return deliveries.undelivered(EmailSource.STATEMENT, statementIds);
    }

    /**
     * A correction (decision 47): the statement is calculated again with the current data and stored as the next
     * version; it replaces the sent one when it is sent.
     */
    StatementRow correct(long statementId) {
        statements.lockStatement(statementId);
        StatementRow statement = sendable(statementId);
        if (!"SENT".equals(statement.status()) || statements.hasOpenCorrection(statementId)) {
            throw new ConflictException(ProblemCodes.STATEMENT_NOT_CORRECTABLE,
                    "Only the latest sent version of a statement can be corrected.");
        }
        Run run = runs.get(statement.runId());
        StatementCalculator.Statement recalculated = runs.compute(run).statements().stream()
                .filter(s -> Objects.equals(s.leaseId(), statement.leaseId())).findFirst()
                .orElseThrow(() -> new ConflictException(ProblemCodes.STATEMENT_NOT_CORRECTABLE,
                        "The lease no longer belongs to the period."));
        long id = statements.insertStatement(run.id(), recalculated, statement.statementVersion() + 1,
                statement.id(), runs.placements(run.propertyId()));
        return statements.statement(id).orElseThrow();
    }

    @Transactional(readOnly = true)
    List<Deadline> deadlines() {
        LocalDate today = LocalDate.now(clock);
        List<Deadline> result = new ArrayList<>();
        for (DeadlineRow row : statements.deadlineRows()) {
            UtilityStatementLaw law = law(row.propertyId());
            if (!law.hasDeadline()) {
                // No legal deadline outside Germany (decision 200): nothing to remind of.
                continue;
            }
            LocalDate from;
            LocalDate to;
            boolean ownRun;
            if (row.runId() == null) {
                from = LocalDate.of(today.getYear() - 1, 1, 1);
                to = LocalDate.of(today.getYear() - 1, 12, 31);
                ownRun = false;
            } else {
                from = row.runFrom();
                to = row.runTo();
                ownRun = true;
                // A later period that has ended without a run of its own is due first.
                while (to.plusYears(1).isBefore(today)) {
                    from = from.plusYears(1);
                    to = to.plusYears(1);
                    ownRun = false;
                }
            }
            LocalDate deadline = law.deadline(to).orElseThrow();
            RunStatus status = ownRun ? RunStatus.valueOf(row.runStatus()) : null;
            int undelivered = ownRun ? undelivered(row.notPosted()).size() : 0;
            int delivered = row.sent() - undelivered;
            boolean done = ownRun && status == RunStatus.FINAL && delivered >= row.billed();
            DeadlineState state = state(today, deadline, done);
            result.add(new Deadline(row.propertyId(), row.propertyName(), from, to, deadline,
                    ownRun ? row.runId() : null, status, ownRun ? row.billed() : 0, ownRun ? delivered : 0,
                    undelivered, state));
        }
        return result;
    }

    /** Done, missed, due within three months, or open (decision 48). */
    static DeadlineState state(LocalDate today, LocalDate deadline, boolean done) {
        if (done) {
            return DeadlineState.DONE;
        }
        if (today.isAfter(deadline)) {
            return DeadlineState.MISSED;
        }
        return today.isBefore(deadline.minusMonths(WARNING_MONTHS)) ? DeadlineState.OPEN : DeadlineState.DUE_SOON;
    }

    /** Checks the templates of the statement letters, for emails also the accompanying text (requirement 217). */
    @Transactional(readOnly = true)
    void requireTemplates(boolean email) {
        letters.requireUsable(email);
    }

    /** The legal frame of the property's statements (requirement 064). */
    UtilityStatementLaw law(long propertyId) {
        return UtilityStatementLaw.of(jurisdiction(propertyId));
    }

    Jurisdiction jurisdiction(long propertyId) {
        return jurisdictions.ofProperty(propertyId);
    }

    static LocalDate deadline(LocalDate periodTo) {
        return periodTo.plusMonths(DEADLINE_MONTHS);
    }

    private StatementRow writeLetter(StatementRow statement, LocalDate date) {
        Run run = runs.get(statement.runId());
        LeasePayer lease = leases.payers(List.of(statement.leaseId())).get(statement.leaseId());
        byte[] pdf = letterPdf(statement, date);
        String fileName = "Nebenkostenabrechnung-" + run.periodFrom().getYear() + "-"
                + (lease.reference() == null ? statement.leaseId() : lease.reference())
                + (statement.statementVersion() > 1 ? "-v" + statement.statementVersion() : "") + ".pdf";
        // The tenants see a statement in the portal once it is sent (decision 92), not drafts printed before.
        long documentId = documents.storeForLease(statement.leaseId(), fileName, pdf, DocumentCategory.STATEMENT,
                null, !"DRAFT".equals(statement.status()));
        statements.setDocument(statement.id(), documentId);
        return statements.statement(statement.id()).orElseThrow();
    }

    /**
     * The letter of a statement of a lease as PDF, dated {@code date}, in the language of the lease and the current
     * letter layout; nothing is stored (also the layout preview with a real record, requirement 217).
     */
    byte[] letterPdf(StatementRow statement, LocalDate date) {
        Run run = runs.get(statement.runId());
        LeasePayer lease = leases.payers(List.of(statement.leaseId())).get(statement.leaseId());
        Map<String, String> scopes = new LinkedHashMap<>();
        runs.unitNames(run.propertyId()).forEach((id, name) -> scopes.put("u" + id, name));
        runs.buildingNames(run.propertyId()).forEach((id, name) -> scopes.put("b" + id, name));
        ManagedBankAccount account = accounts.findAll().stream()
                .filter(a -> a.propertyIds().contains(run.propertyId())).findFirst()
                .or(() -> accounts.findAll().stream().findFirst()).orElse(null);
        StatementRepository.LetterContext context = statements.letterContext(statement.leaseId()).orElseThrow();
        List<StatementRepository.LineRow> lines = statements.lines(statement.id());
        StatementRow previous = statements.previousYear(statement.leaseId(), run.propertyId(), run.periodFrom())
                .orElse(null);
        UtilityStatementLaw law = law(run.propertyId());
        boolean heating = lines.stream().anyMatch(l -> l.key() == AllocationKey.HEATING_COSTS);
        StatementLetterData.Input data = new StatementLetterData.Input(statement, lines, runs.costTypeNames(),
                runs.costTypeCodes(), previous, previous == null ? List.of() : statements.lines(previous.id()),
                run.periodFrom(), run.periodTo(), date, lease, account,
                context.street() + " " + context.houseNumber() + ", " + context.city(), context.organization(),
                run.heating(), heating ? runs.heatingCosts(run.id()) : Map.of(),
                heating ? runs.heatingMeters(statement.leaseId(), statement.periodFrom(), statement.periodTo())
                        : List.of(),
                prepayments.current(statement.leaseId(), date), statements.contact(run.propertyId()),
                law.laborCostSection(), statements.tenantsHavePortal(statement.leaseId()),
                runs.checkSettings().markChangePercent());
        StatementLetters.Letter letter = new StatementLetters.Letter(data, scopes, context,
                statement.balance().signum() > 0 ? date.plusDays(PAYMENT_DAYS) : null, law);
        return DocumentLanguage.call(languages.forLease(statement.leaseId()), () -> letters.render(letter));
    }

    /**
     * The letter of a statement for the layout preview (requirement 217, L54): dated with its sending date or today;
     * statements without letter (no lease, no prepayments, run not final) give 404.
     */
    @Transactional(readOnly = true)
    byte[] previewLetter(long statementId) {
        StatementRow statement = statements.statement(statementId).orElseThrow(StatementSendingService::notFound);
        if (statement.leaseId() == null || !statement.billed()
                || runs.get(statement.runId()).status() != RunStatus.FINAL) {
            throw notFound();
        }
        return letterPdf(statement, statement.sentDate() != null ? statement.sentDate() : LocalDate.now(clock));
    }

    /** The newest statements with a letter for the layout preview, labelled "reference · year · property". */
    @Transactional(readOnly = true)
    List<StatementRepository.LayoutSample> layoutSamples(int limit) {
        return statements.recentWithLetter(limit);
    }

    /** A statement of a lease with prepayments in a final run. */
    private StatementRow sendable(long statementId) {
        StatementRow statement = statements.statement(statementId).orElseThrow(StatementSendingService::notFound);
        finalRun(statement.runId());
        if (statement.leaseId() == null || !statement.billed()) {
            throw new ConflictException(ProblemCodes.STATEMENT_NOT_BILLED,
                    "Only statements of leases with prepayments are sent.");
        }
        return statement;
    }

    private Run finalRun(long runId) {
        Run run = runs.get(runId);
        if (run.status() != RunStatus.FINAL) {
            throw new ConflictException(ProblemCodes.STATEMENT_RUN_NOT_FINAL,
                    "Letters are written and sent for final runs only.");
        }
        return run;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
