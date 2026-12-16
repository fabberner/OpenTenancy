package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.DirectDebitRepository.Account;
import org.opentenancy.accounting.DirectDebitRepository.Line;
import org.opentenancy.accounting.DirectDebitRepository.Mandate;
import org.opentenancy.accounting.DirectDebitRepository.MandateData;
import org.opentenancy.accounting.DirectDebitRepository.MandateStatus;
import org.opentenancy.accounting.DirectDebitRepository.Run;
import org.opentenancy.accounting.DirectDebitRepository.RunStatus;
import org.opentenancy.accounting.Pain008Writer.Collection;
import org.opentenancy.accounting.Pain008Writer.Creditor;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * SEPA direct debit (requirement 181, decisions 509–515, ADR-055): creditor identifiers, mandates with their form and
 * pre-notification, monthly runs and the pain.008 file. Collections and returned debits are booked by the statement
 * import ({@link PaymentService}).
 */
@Service
@Transactional
class DirectDebitService {

    static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Working days a file must be created before the collection date (decision 512). */
    static final int LEAD_WORKING_DAYS = 2;
    /** Days a pre-notification must be sent before the collection (decision 512). */
    static final int NOTICE_DAYS = 14;
    /** A mandate not used for this long has expired (SEPA rules). */
    static final int EXPIRY_MONTHS = 36;
    static final Set<ChargeType> MONTHLY = Set.copyOf(EnumSet.of(ChargeType.RENT, ChargeType.HOUSE_MONEY,
            ChargeType.SPECIAL_LEVY));
    private static final Set<ChargeType> STATEMENTS = EnumSet.of(ChargeType.STATEMENT_BALANCE, ChargeType.SETTLEMENT);

    private final DirectDebitRepository directDebits;
    private final PaymentRepository payments;
    private final DunningRepository dunning;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final PdfRenderer pdf;
    private final MessageSource messages;
    private final ChargeRepository charges;
    private final LeaseBillingQuery leases;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Mandates touch documents, emails and the charges of two kinds of debtors.
    DirectDebitService(DirectDebitRepository directDebits, PaymentRepository payments, DunningRepository dunning,
            DocumentArchive documents, EmailDispatch emails, CorrespondenceLanguages languages, PdfRenderer pdf,
            MessageSource messages, ChargeRepository charges, LeaseBillingQuery leases, Clock clock) {
        this.directDebits = directDebits;
        this.payments = payments;
        this.dunning = dunning;
        this.documents = documents;
        this.emails = emails;
        this.languages = languages;
        this.pdf = pdf;
        this.messages = messages;
        this.charges = charges;
        this.leases = leases;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(BERLIN));
    }

    // Creditor identifiers (decision 510)

    @Transactional(readOnly = true)
    String organizationCreditorId() {
        return directDebits.organizationCreditorId().orElse(null);
    }

    /** The managed bank accounts with their own creditor identifiers. */
    @Transactional(readOnly = true)
    List<Account> accounts() {
        return directDebits.accounts();
    }

    void setOrganizationCreditorId(String value) {
        directDebits.setOrganizationCreditorId(validCreditorId(value));
    }

    void setAccountCreditorId(long bankAccountId, String value) {
        account(bankAccountId);
        directDebits.setAccountCreditorId(bankAccountId, validCreditorId(value));
    }

    private static String validCreditorId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String id = CreditorId.normalize(value);
        if (id == null) {
            throw new FieldValidationException("creditorId", "CreditorId");
        }
        return id;
    }

    // Mandates (decision 511)

    @Transactional(readOnly = true)
    List<Mandate> mandates(Debtor debtor) {
        return directDebits.mandates(debtor);
    }

    @Transactional(readOnly = true)
    Mandate mandate(long id) {
        return directDebits.mandate(id).orElseThrow(DirectDebitService::notFound);
    }

    /** A new mandate; without signature date it waits for the signed form (or the online confirmation). */
    long createMandate(Debtor debtor, MandateData data) {
        requireDebtor(debtor);
        MandateData valid = valid(data);
        if (directDebits.mandates(debtor).stream().anyMatch(m -> m.status() == MandateStatus.ACTIVE
                || m.status() == MandateStatus.PENDING)) {
            throw new ConflictException(ProblemCodes.MANDATE_EXISTS, "The debtor has an active mandate.");
        }
        String base = directDebits.debtorReference(debtor);
        String reference = (base == null ? "D" + debtor.id() : base) + "-"
                + String.format("%02d", directDebits.countMandates(debtor) + 1);
        return directDebits.insertMandate(debtor, valid, reference.length() > 35 ? reference.substring(0, 35)
                : reference, valid.signedOn() == null ? MandateStatus.PENDING : MandateStatus.ACTIVE);
    }

    void updateMandate(long id, int version, MandateData data) {
        Mandate mandate = mandate(id);
        if (mandate.status() == MandateStatus.REVOKED) {
            throw new FieldValidationException("status", "Revoked");
        }
        MandateData valid = valid(data);
        MandateStatus status = mandate.status() == MandateStatus.PENDING && valid.signedOn() != null
                ? MandateStatus.ACTIVE : mandate.status();
        if (!directDebits.updateMandate(id, version, valid, status)) {
            throw new ConcurrentModificationException();
        }
    }

    void revoke(long id, int version, LocalDate on) {
        mandate(id);
        if (!directDebits.setMandateStatus(id, version, MandateStatus.REVOKED, on == null ? today() : on)) {
            throw new ConcurrentModificationException();
        }
    }

    /** A suspended mandate (after a returned debit) is used again, e.g. after the debtor confirmed the account. */
    void reactivate(long id, int version) {
        Mandate mandate = mandate(id);
        if (mandate.status() != MandateStatus.SUSPENDED) {
            throw new FieldValidationException("status", "NotSuspended");
        }
        if (!directDebits.setMandateStatus(id, version, MandateStatus.ACTIVE, null)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Stores the signed mandate form with the lease (or the property of a unit account). */
    long uploadSigned(long id, String fileName, byte[] content) {
        Mandate mandate = mandate(id);
        long documentId = mandate.debtor().isLease()
                ? documents.storeForLease(mandate.debtor().id(), fileName, content, DocumentCategory.CONTRACT,
                        mandate.reference())
                : documents.storeForProperty(dunning.propertyOf(mandate.debtor()), null, fileName, content.length,
                        new org.springframework.core.io.ByteArrayResource(content), DocumentCategory.CONTRACT);
        directDebits.setMandateDocument(id, documentId);
        return documentId;
    }

    /**
     * The mandate form (decision 511) with the creditor, the mandate reference, the debtor's account and the
     * pre-notification of the amount and due day (decision 512).
     */
    @Transactional(readOnly = true)
    byte[] mandateForm(long id) {
        Mandate mandate = mandate(id);
        String creditorId = creditorIdFor();
        BigDecimal amount = monthlyAmount(mandate.debtor());
        return DocumentLanguage.call(language(mandate.debtor()), () -> {
            Locale locale = DocumentLanguage.locale();
            LetterFormat format = DocumentLanguage.format();
            String creditor = directDebits.organizationName();
            Map<String, Object> data = new HashMap<>();
            data.put("title", text(locale, "form.title"));
            data.put("creditor", creditor);
            data.put("creditorId", creditorId == null ? "–" : creditorId);
            data.put("reference", mandate.reference());
            data.put("authorisation", text(locale, "form.authorisation", creditor));
            data.put("note", text(locale, "form.note"));
            data.put("prenotification", amount.signum() > 0 ? text(locale, "form.prenotification",
                    format.money(amount), directDebits.debtorReference(mandate.debtor())) : null);
            data.put("debtorName", mandate.data().debtorName());
            data.put("iban", mandate.data().iban().replaceAll("(.{4})(?!$)", "$1 "));
            data.put("bic", mandate.data().bic() == null ? "" : mandate.data().bic());
            Map<String, String> labels = new HashMap<>();
            for (String key : List.of("creditor", "creditorId", "reference", "debtor", "iban", "bic", "place",
                    "signature")) {
                labels.put(key, text(locale, "form.label." + key));
            }
            data.put("label", labels);
            return pdf.render("sepa-mandate", data, locale);
        });
    }

    // Runs (decisions 512–514)

    @Transactional(readOnly = true)
    PageResponse<Run> runs(PageQuery query) {
        return directDebits.list(query);
    }

    @Transactional(readOnly = true)
    Run run(long id) {
        return directDebits.run(id).orElseThrow(DirectDebitService::notFound);
    }

    @Transactional(readOnly = true)
    List<Line> lines(long runId) {
        run(runId);
        return directDebits.lines(runId);
    }

    /**
     * A draft run: one line per active mandate of the account with the open charges due in the month; additional
     * payments from statements only when asked; older arrears never.
     */
    long createRun(long bankAccountId, YearMonth month, LocalDate collectionDate, boolean withStatements) {
        Account account = account(bankAccountId);
        if (creditorIdOf(account) == null) {
            throw new ConflictException(ProblemCodes.CREDITOR_ID_MISSING, "The creditor identifier is missing.");
        }
        LocalDate earliest = TargetCalendar.addWorkingDays(today(), LEAD_WORKING_DAYS);
        if (collectionDate.isBefore(earliest) || !TargetCalendar.workingDay(collectionDate)) {
            throw new FieldValidationException("collectionDate", "CollectionDate");
        }
        long runId = directDebits.insertRun(bankAccountId, month.atDay(1), collectionDate);
        LocalDate expiredBefore = today().minusMonths(EXPIRY_MONTHS);
        for (Mandate mandate : directDebits.activeMandatesForAccount(bankAccountId)) {
            if (mandate.data().signedOn() == null || mandate.lastUsedOn() != null
                    && mandate.lastUsedOn().isBefore(expiredBefore)) {
                continue;
            }
            List<Long> chargeIds = new ArrayList<>();
            // A month whose charges are not generated yet (decision 512: announced 14 days ahead) is planned.
            BigDecimal amount = month.isAfter(YearMonth.from(today())) ? planned(mandate.debtor(), month)
                    : BigDecimal.ZERO;
            for (OpenCharge c : payments.openCharges(mandate.debtor())) {
                boolean monthly = MONTHLY.contains(c.type()) && YearMonth.from(c.dueDate()).equals(month);
                boolean statement = withStatements && STATEMENTS.contains(c.type()) && !c.dueDate().isAfter(
                        month.atEndOfMonth());
                if ((monthly || statement) && c.open().signum() > 0) {
                    chargeIds.add(c.chargeId());
                    amount = amount.add(c.open());
                }
            }
            if (amount.signum() > 0) {
                String sequence = mandate.lastUsedOn() == null ? "FRST" : "RCUR";
                directDebits.insertLine(runId, mandate, chargeIds, amount, sequence, "OT" + runId + "M" + mandate.id());
            }
        }
        return runId;
    }

    void setIncluded(long runId, long lineId, int version, boolean included) {
        requireDraft(run(runId));
        if (directDebits.lines(runId).stream().noneMatch(l -> l.id() == lineId)) {
            throw notFound();
        }
        if (!directDebits.setIncluded(lineId, version, included)) {
            throw new ConcurrentModificationException();
        }
    }

    void deleteRun(long runId) {
        requireDraft(run(runId));
        directDebits.deleteRun(runId);
    }

    /** Lines whose amount was not pre-notified, or too late for the collection date (decision 512). */
    @Transactional(readOnly = true)
    List<Line> unnotified(long runId) {
        Run run = run(runId);
        List<Line> result = new ArrayList<>();
        for (Line line : directDebits.lines(runId)) {
            Mandate m = mandate(line.mandateId());
            boolean amountKnown = m.notifiedAmount() != null && m.notifiedAmount().compareTo(line.amount()) == 0;
            boolean inTime = m.notifiedOn() != null && !m.notifiedOn().plusDays(NOTICE_DAYS).isAfter(
                    run.collectionDate());
            if (line.included() && !(amountKnown && inTime)) {
                result.add(line);
            }
        }
        return result;
    }

    /** Pre-notification by email; returns the lines whose debtors have no email (they need a letter). */
    List<Line> sendPreNotifications(long runId) {
        Run run = run(runId);
        List<Line> withoutEmail = new ArrayList<>();
        for (Line line : unnotified(runId)) {
            Debtor debtor = line.debtor();
            EmailDispatch.Queued queued = DocumentLanguage.call(language(debtor), () -> {
                Locale locale = DocumentLanguage.locale();
                LetterFormat format = DocumentLanguage.format();
                String subject = text(locale, "notice.subject");
                String message = text(locale, "notice.text", format.money(line.amount()),
                        format.date(run.collectionDate()), line.mandateReference(),
                        creditorIdFor() == null ? "" : creditorIdFor());
                if (debtor.isLease() && !emails.reachable(debtor.id(), false)) {
                    return null;
                }
                return debtor.isLease()
                        ? emails.toLease(EmailSource.DIRECT_DEBIT, line.mandateId(), debtor.id(), subject, message,
                                List.of())
                        : emailOwners(debtor, line.mandateId(), subject, message);
            });
            if (queued == null || queued.recipients() == 0) {
                withoutEmail.add(line);
            } else {
                directDebits.notified(line.mandateId(), line.amount(), today());
            }
        }
        return withoutEmail;
    }

    /** Records a pre-notification made by letter or otherwise. */
    void markNotified(long runId, long lineId) {
        Line line = directDebits.lines(runId).stream().filter(l -> l.id() == lineId).findFirst()
                .orElseThrow(DirectDebitService::notFound);
        directDebits.notified(line.mandateId(), line.amount(), today());
    }

    /** Creates the pain.008 file (ADR-055); the lines are fixed from now on and the mandates count as used. */
    byte[] createFile(long runId) {
        Run run = run(runId);
        requireDraft(run);
        List<Line> lines = directDebits.lines(runId).stream().filter(Line::included).toList();
        if (lines.isEmpty()) {
            throw new FieldValidationException("lines", "NoLines");
        }
        String messageId = "OT" + runId + "-" + today().toString().replace("-", "");
        LocalDateTime createdAt = LocalDateTime.now(clock.withZone(BERLIN));
        directDebits.setRunFile(runId, messageId, clock.instant());
        for (Line line : lines) {
            directDebits.used(line.mandateId(), run.collectionDate());
        }
        return write(run(runId), lines, messageId, createdAt);
    }

    /** The file of a created run, written again from its fixed lines. */
    @Transactional(readOnly = true)
    byte[] file(long runId) {
        Run run = run(runId);
        if (run.status() == RunStatus.DRAFT) {
            throw new FieldValidationException("status", "Draft");
        }
        return write(run, directDebits.lines(runId).stream().filter(Line::included).toList(), run.messageId(),
                LocalDateTime.ofInstant(run.fileCreatedAt(), BERLIN));
    }

    void markSubmitted(long runId, int version) {
        Run run = run(runId);
        if (run.status() != RunStatus.CREATED) {
            throw new FieldValidationException("status", "NotCreated");
        }
        if (!directDebits.setRunStatus(runId, version, RunStatus.SUBMITTED)) {
            throw new ConcurrentModificationException();
        }
    }

    private byte[] write(Run run, List<Line> lines, String messageId, LocalDateTime createdAt) {
        Account account = account(run.bankAccountId());
        Creditor creditor = new Creditor(directDebits.organizationName(), account.iban(), account.bic(),
                creditorIdOf(account));
        List<Collection> collections = lines.stream().map(l -> {
            Mandate m = mandate(l.mandateId());
            String purpose = (l.debtor().isLease() ? "Miete " : "Hausgeld ")
                    + String.format("%02d/%d", run.month().getMonthValue(), run.month().getYear()) + " "
                    + directDebits.debtorReference(l.debtor());
            return new Collection(l.endToEndId(), l.amount(), m.reference(), m.data().signedOn(),
                    m.data().debtorName(), m.data().iban(), m.data().bic(), l.sequenceType(), purpose);
        }).toList();
        return Pain008Writer.write(messageId, createdAt, creditor, run.collectionDate(), collections);
    }

    // Helpers

    private EmailDispatch.Queued emailOwners(Debtor debtor, long sourceId, String subject, String message) {
        EmailDispatch.Queued last = null;
        int recipients = 0;
        for (long contactId : dunning.ownerContacts(debtor.id())) {
            if (!emails.reachable(contactId, true)) {
                continue;
            }
            last = emails.toContact(EmailSource.DIRECT_DEBIT, sourceId, contactId, subject, message, List.of());
            recipients += last.recipients();
        }
        return last == null ? null : new EmailDispatch.Queued(last.emailId(), recipients, last.withoutEmail());
    }

    /**
     * The monthly amount of a month not charged yet: the rent components of the lease for that month (as the charge
     * generation will create them), the latest house money of a unit account.
     */
    private BigDecimal planned(Debtor debtor, YearMonth month) {
        if (!debtor.isLease()) {
            return directDebits.latestHouseMoney(debtor.id());
        }
        YearMonth start = charges.accountingStart().map(YearMonth::from).orElse(null);
        return leases.findActivated(debtor.id())
                .map(lease -> ChargeGenerator.targets(lease, start, month).stream()
                        .filter(t -> MONTHLY.contains(t.type()) && YearMonth.from(t.periodFrom()).equals(month))
                        .map(TargetCharge::amount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .orElse(BigDecimal.ZERO);
    }

    /** The amount collected monthly: the open charges of the coming month, else of the current one. */
    private BigDecimal monthlyAmount(Debtor debtor) {
        YearMonth next = YearMonth.from(today()).plusMonths(1);
        BigDecimal sum = BigDecimal.ZERO;
        for (OpenCharge c : payments.openCharges(debtor)) {
            if (MONTHLY.contains(c.type()) && YearMonth.from(c.dueDate()).equals(next)) {
                sum = sum.add(c.open());
            }
        }
        return sum;
    }

    private String creditorIdFor() {
        return directDebits.organizationCreditorId().orElse(null);
    }

    private String creditorIdOf(Account account) {
        return account.creditorId() != null ? account.creditorId()
                : directDebits.organizationCreditorId().orElse(null);
    }

    private org.opentenancy.shared.language.Language language(Debtor debtor) {
        return debtor.isLease() ? languages.lease(debtor.id()).language() : languages.organization();
    }

    private Account account(long id) {
        return directDebits.account(id).orElseThrow(() -> new FieldValidationException("bankAccountId",
                "BankAccountExists"));
    }

    private void requireDebtor(Debtor debtor) {
        if (directDebits.debtorReference(debtor) == null && dunning.propertyOf(debtor) == null) {
            throw new FieldValidationException(debtor.isLease() ? "leaseId" : "unitAccountId", "DebtorExists");
        }
    }

    private static void requireDraft(Run run) {
        if (run.status() != RunStatus.DRAFT) {
            throw new ConflictException(ProblemCodes.RUN_NOT_DRAFT, "The file of the run was created already.");
        }
    }

    private static MandateData valid(MandateData d) {
        String iban = Iban.normalize(d.iban());
        if (iban == null || !Iban.isValid(iban)) {
            throw new FieldValidationException("iban", "Iban");
        }
        String bic = d.bic() == null || d.bic().isBlank() ? null : d.bic().replace(" ", "").toUpperCase(Locale.ROOT);
        if (bic != null && !bic.matches("[A-Z]{6}[A-Z0-9]{2}([A-Z0-9]{3})?")) {
            throw new FieldValidationException("bic", "Bic");
        }
        return new MandateData(d.debtorName().strip(), iban, bic, d.signedOn());
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage("directDebit." + key, args, locale);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
