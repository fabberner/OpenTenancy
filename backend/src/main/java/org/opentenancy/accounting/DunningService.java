package org.opentenancy.accounting;

import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.security.Permission;

import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.DunningRepository.Item;
import org.opentenancy.accounting.DunningRepository.Level;
import org.opentenancy.accounting.DunningRepository.Notice;
import org.opentenancy.accounting.DunningRepository.Settings;
import org.opentenancy.accounting.DunningRepository.Status;
import org.opentenancy.accounting.DunningRules.LastNotice;
import org.opentenancy.accounting.DunningRules.Overdue;
import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.opentenancy.templates.LayoutSampleSource;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import org.jooq.DSLContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Open items, dunning proposals, approval with PDF letter, cancellation (requirement 009). */
@Service
@Transactional
class DunningService {


    private final NotificationService notifications;
    private final DunningRepository notices;
    private final PaymentRepository payments;
    private final ChargeRepository charges;
    private final ManagedBankAccountRepository accounts;
    private final LeaseBillingQuery leases;
    private final DocumentArchive documents;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final DSLContext dsl;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Dunning touches all of these; a facade would only hide them.
    DunningService(DunningRepository notices, PaymentRepository payments, ChargeRepository charges,
            ManagedBankAccountRepository accounts, LeaseBillingQuery leases, DocumentArchive documents,
            DocumentTemplates templates, LetterFrames frames, MessageSource messages, DSLContext dsl,
            EmailDispatch emails, CorrespondenceLanguages languages, ApplicationEventPublisher events,
            Jurisdictions jurisdictions, Clock clock, NotificationService notifications) {
        this.notifications = notifications;
        this.notices = notices;
        this.payments = payments;
        this.charges = charges;
        this.accounts = accounts;
        this.leases = leases;
        this.documents = documents;
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.dsl = dsl;
        this.emails = emails;
        this.languages = languages;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /**
     * Letters go out in the correspondence language of the (first) tenant or owner (requirement 057), of the
     * recipient of letters of a unit if one is marked (requirement 215).
     */
    private Language language(Long leaseId, Long unitAccountId, LocalDate day) {
        return leaseId != null ? languages.forLease(leaseId)
                : languages.forContacts(notices.recipientContacts(unitAccountId, day));
    }

    /** A lease with overdue charges. */
    record OpenItem(LeasePayer lease, List<Overdue> overdue, BigDecimal totalOverdue, LocalDate oldestDueDate,
            long daysOverdue, int lastLevel, boolean terminationHint) {

        MissingRent.AgeBand ageBand() {
            return MissingRent.AgeBand.of(daysOverdue);
        }
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    @Transactional(readOnly = true)
    Settings settings() {
        return notices.settings();
    }

    void saveSettings(int version, BigDecimal minimumAmount, int graceDays, Integer rentMissingAfterDays,
            List<Level> levels) {
        int missingAfter = rentMissingAfterDays != null ? rentMissingAfterDays
                : notices.settings().rentMissingAfterDays();
        if (!notices.saveSettings(version, minimumAmount, graceDays, missingAfter, levels)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * All leases with missing charges (requirement 066: unpaid after the due date plus the organization's days), the
     * highest amount first.
     */
    @Transactional(readOnly = true)
    List<OpenItem> openItems(OpenItemFilter filter) {
        return filter.apply(openItems());
    }

    @Transactional(readOnly = true)
    List<OpenItem> openItems() {
        LocalDate today = today();
        int afterDays = notices.settings().rentMissingAfterDays();
        Map<Debtor, Notice> last = notices.lastApproved();
        List<OpenItem> items = new ArrayList<>();
        for (LeasePayer lease : leases.payers()) {
            List<Overdue> overdue = overdue(Debtor.lease(lease.leaseId()), today).stream()
                    .filter(o -> MissingRent.isMissing(o.dueDate(), today, afterDays)).toList();
            if (overdue.isEmpty()) {
                continue;
            }
            BigDecimal total = overdue.stream().map(Overdue::open).reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate oldest = overdue.stream().map(Overdue::dueDate).min(LocalDate::compareTo).orElseThrow();
            Notice notice = last.get(Debtor.lease(lease.leaseId()));
            int level = notice == null || notices.settled(notice.id()) ? 0 : notice.level();
            // The termination hint follows §§ 543, 569 BGB: Germany only (requirement 064).
            boolean termination = jurisdictions.ofLease(lease.leaseId()).covers(LegalArea.DUNNING)
                    && DunningRules.relevantForTermination(overdue, lease.monthlyRent());
            items.add(new OpenItem(lease, overdue, total, oldest, ChronoUnit.DAYS.between(oldest, today), level,
                    termination));
        }
        items.sort(Comparator.comparing(OpenItem::totalOverdue).reversed()
                .thenComparing(i -> i.lease().leaseId()));
        return items;
    }

    /**
     * Creates or updates the drafts of all leases and WEG unit accounts (ADR-020) that need a notice; returns the
     * number of drafts.
     */
    int propose() {
        ProposalRun run = prepareProposals();
        int drafts = 0;
        Map<Long, Integer> newArrears = new java.util.TreeMap<>();
        for (Debtor debtor : run.debtors()) {
            Proposal proposal = propose(run, debtor);
            drafts += proposal.drafts();
            if (proposal.newArrearsOf() != null) {
                newArrears.merge(proposal.newArrearsOf(), 1, Integer::sum);
            }
        }
        notifyArrears(newArrears, run.today());
        return drafts;
    }

    /** What all proposals of a run have in common, and the debtors to look at. */
    record ProposalRun(LocalDate today, Settings settings, Map<Debtor, Notice> lastApproved, List<Debtor> debtors) {
    }

    /** The drafts of a debtor (0 or 1), and the property when its arrears are new. */
    record Proposal(int drafts, Long newArrearsOf) {
    }

    @Transactional(readOnly = true)
    ProposalRun prepareProposals() {
        LocalDate today = today();
        List<Debtor> debtors = new ArrayList<>();
        leases.payers().forEach(lease -> debtors.add(Debtor.lease(lease.leaseId())));
        notices.unitAccountIds(today).forEach(id -> debtors.add(Debtor.unitAccount(id)));
        return new ProposalRun(today, notices.settings(), notices.lastApproved(), debtors);
    }

    /** Creates, updates or discards the draft of one debtor; the nightly job does each in its own transaction. */
    Proposal propose(ProposalRun run, Debtor debtor) {
        List<Overdue> overdue = overdue(debtor, run.today());
        Notice previous = run.lastApproved().get(debtor);
        LastNotice lastNotice = previous == null ? null
                : new LastNotice(previous.level(), previous.deadline(), notices.settled(previous.id()));
        int level = DunningRules.proposedLevel(overdue, run.settings().policy(), lastNotice, run.today());
        Notice draft = notices.draft(debtor).orElse(null);
        if (level == 0) {
            if (draft != null && overdue.isEmpty()) {
                notices.setStatus(draft.id(), null, Status.DRAFT, Status.DISCARDED);
            }
            return new Proposal(0, null);
        }
        BigDecimal fee = run.settings().level(level).fee();
        BigDecimal total = overdue.stream().map(Overdue::open).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Item> items = overdue.stream().map(o -> new Item(o.chargeId(), o.open())).toList();
        if (draft != null) {
            notices.updateDraft(draft.id(), level, fee, total, items);
            return new Proposal(1, null);
        }
        notices.insertDraft(debtor, level, fee, total, items);
        return new Proposal(1, notices.propertyOf(debtor));
    }

    /** Requirement 144: new arrears per property, once a day. */
    void notifyArrears(Map<Long, Integer> newArrears, LocalDate today) {
        newArrears.forEach((propertyId, count) -> notifications.notifyOnce(NotificationKind.RENT_ARREARS, propertyId,
                Map.of("count", String.valueOf(count)),
                notifications.responsibleOr(propertyId, Permission.ACCOUNTING_WRITE), today));
    }

    /** Reference and owners of a unit account with notices. */
    @Transactional(readOnly = true)
    Payer owners(long unitAccountId) {
        return notices.unitAccountPayer(unitAccountId, today());
    }

    /** No owner of the unit account has a postal address: its letters go to the property (decision 613). */
    @Transactional(readOnly = true)
    boolean ownerAddressMissing(long unitAccountId) {
        return notices.unitAccountAddress(unitAccountId, today()).isEmpty();
    }

    @Transactional(readOnly = true)
    PageResponse<Notice> list(Status status, Long leaseId, PageQuery query) {
        return notices.list(status, leaseId, query);
    }

    PageResponse<Notice> list(DunningRepository.NoticeFilter filter, PageQuery query) {
        return notices.list(filter, query);
    }

    @Transactional(readOnly = true)
    Notice get(long id) {
        return notices.find(id).orElseThrow(DunningService::notFound);
    }

    @Transactional(readOnly = true)
    List<Item> items(long id) {
        get(id);
        return notices.items(id);
    }

    /** An approved notice with the language its letter was written in (requirement 217, L55; not stored). */
    record Approved(Notice notice, Language letterLanguage) {
    }

    /**
     * Approves a draft: re-checks the amounts, creates the letter as PDF document of the lease and the fee as charge.
     * A lease paid off in the meantime gets no notice; the draft is discarded. A broken dunning template or letter
     * layout refuses the approval before anything changes, and the letter is written before the fee is charged, so
     * no fee is left without a letter (requirement 217, L41).
     */
    @Transactional(noRollbackFor = ConflictException.class)
    Approved approve(long id, int version) {
        notices.lock(id);
        Notice draft = get(id);
        if (draft.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.DUNNING_NOT_DRAFT, "Only drafts can be approved or discarded.");
        }
        if (draft.version() != version) {
            throw new ConcurrentModificationException();
        }
        templates.requireUsable(DocumentType.DUNNING_LETTER);
        frames.requireUsable();
        LocalDate today = today();
        Debtor debtor = draft.debtor();
        if (debtor.isLease()) {
            leases.lockActivated(debtor.id());
        }
        List<Overdue> overdue = overdue(debtor, today);
        if (overdue.isEmpty()) {
            notices.setStatus(id, null, Status.DRAFT, Status.DISCARDED);
            throw new ConflictException(ProblemCodes.NOTHING_OVERDUE,
                    "The lease has been paid off in the meantime; the draft was discarded.");
        }
        Settings settings = notices.settings();
        Level level = settings.level(draft.level());
        BigDecimal total = overdue.stream().map(Overdue::open).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Item> items = overdue.stream().map(o -> new Item(o.chargeId(), o.open())).toList();
        LocalDate deadline = today.plusDays(level.deadlineDays());
        Payer payer = payer(debtor, today);
        Language language = debtor.isLease() ? language(debtor.id(), null, today)
                : language(null, debtor.id(), today);
        byte[] letter = DocumentLanguage.call(language,
                () -> letter(debtor, payer, level, overdue, total, today, deadline));
        notices.updateDraft(id, draft.level(), level.fee(), total, items);
        Long feeCharge = level.fee().signum() <= 0 ? null : debtor.isLease()
                ? charges.insert(debtor.id(), ChargeType.DUNNING_FEE, null, ChargeOrigin.GENERATED, today, today,
                        level.fee(), deadline, level.name())
                : charges.insertUnitAccountFee(debtor.id(), today, level.fee(), deadline, level.name());
        String fileName = "Mahnung-" + draft.level() + "-" + (payer.reference() == null ? debtor.id()
                : payer.reference()) + "-" + today + ".pdf";
        long document = debtor.isLease()
                ? documents.storeForLease(debtor.id(), fileName, letter, DocumentCategory.LETTER, level.name(), true)
                : documents.storeForProperty(payer.propertyId(), payer.unitId(), fileName, letter.length,
                        new org.springframework.core.io.ByteArrayResource(letter), DocumentCategory.LETTER);
        if (!notices.approve(id, notices.find(id).orElseThrow().version(), today, deadline, feeCharge, document)) {
            throw new ConcurrentModificationException();
        }
        if (debtor.isLease()) {
            events.publishEvent(ProcessSignal.lease("DUNNING", String.valueOf(draft.level()), debtor.id(),
                    "DUNNING_NOTICE", id));
        }
        return new Approved(get(id), language);
    }

    /**
     * The letter of an approved notice once more, from its stored level, items, total, notice date and deadline, in
     * the current letter layout and the recipient's language, for the preview of the layout (requirement 217, L54).
     * Nothing is saved; other notices give 404.
     */
    @Transactional(readOnly = true)
    byte[] previewLetter(long noticeId) {
        Notice notice = get(noticeId);
        if (notice.status() != Status.APPROVED || notice.noticeDate() == null || notice.deadline() == null) {
            throw notFound();
        }
        Debtor debtor = notice.debtor();
        LocalDate date = notice.noticeDate();
        Level configured = notices.settings().level(notice.level());
        Level level = new Level(configured.level(), configured.name(), notice.fee(), configured.deadlineDays());
        List<Overdue> overdue = notices.items(noticeId).stream()
                .map(i -> new Overdue(i.chargeId(), null, null, null, i.openAmount())).toList();
        Payer payer = payer(debtor, date);
        Language language = debtor.isLease() ? language(debtor.id(), null, date) : language(null, debtor.id(), date);
        return DocumentLanguage.call(language,
                () -> letter(debtor, payer, level, overdue, notice.totalOverdue(), date, notice.deadline()));
    }

    /** The newest approved notices for the layout preview, labelled "reference · level · date" (no names). */
    @Transactional(readOnly = true)
    List<LayoutSampleSource.Sample> layoutSamples(int limit) {
        Settings settings = notices.settings();
        return DocumentLanguage.call(languages.organization(), () -> notices.recentApproved(limit).stream()
                .map(n -> new LayoutSampleSource.Sample(n.id(), n.reference() + " · "
                        + settings.levels().stream().filter(l -> l.level() == n.level()).map(Level::name)
                                .findFirst().orElse(String.valueOf(n.level()))
                        + " · " + DocumentLanguage.format().dates().format(n.noticeDate())))
                .toList());
    }

    /** The tenants of an emailed notice who got no email. */
    record Emailed(Notice notice, List<String> withoutEmail) {
    }

    /** Emails the letter of an approved notice to all current tenants of the lease (decision 62). */
    Emailed email(long id) {
        Notice notice = get(id);
        if (notice.status() != Status.APPROVED || notice.documentId() == null) {
            throw new ConflictException(ProblemCodes.DUNNING_NOT_APPROVED, "Only approved notices are sent.");
        }
        return DocumentLanguage.call(language(notice.leaseId(), notice.unitAccountId(), notice.noticeDate()),
                () -> emailIn(id, notice));
    }

    private Emailed emailIn(long id, Notice notice) {
        String name = notices.settings().level(notice.level()).name();
        String date = date(notice.noticeDate());
        String text = messages.getMessage("dunning.email.text", new Object[] {name, date}, DocumentLanguage.locale());
        if (notice.leaseId() != null) {
            EmailDispatch.Queued queued = emails.toLease(EmailSource.DUNNING_NOTICE, id, notice.leaseId(), name, text,
                    List.of(notice.documentId()));
            return new Emailed(notice, queued.withoutEmail());
        }
        // A unit account: every owner of its period gets the letter (decision 106), or only the marked recipient of
        // letters of the unit (requirement 215).
        List<String> withoutEmail = new ArrayList<>();
        for (long contactId : notices.recipientContacts(notice.unitAccountId(), notice.noticeDate())) {
            withoutEmail.addAll(emails.toContact(EmailSource.DUNNING_NOTICE, id, contactId, name, text,
                    List.of(notice.documentId())).withoutEmail());
        }
        return new Emailed(notice, withoutEmail);
    }

    Notice discard(long id, int version) {
        notices.lock(id);
        Notice notice = get(id);
        if (notice.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.DUNNING_NOT_DRAFT, "Only drafts can be approved or discarded.");
        }
        if (!notices.setStatus(id, version, Status.DRAFT, Status.DISCARDED)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** Cancels an approved notice (e.g. sent by mistake); its fee is reversed by a correction. */
    Notice cancel(long id, int version) {
        notices.lock(id);
        Notice notice = get(id);
        if (notice.status() != Status.APPROVED) {
            throw new ConflictException(ProblemCodes.DUNNING_NOT_APPROVED, "Only approved notices can be cancelled.");
        }
        if (!notices.setStatus(id, version, Status.APPROVED, Status.CANCELLED)) {
            throw new ConcurrentModificationException();
        }
        if (notice.feeChargeId() != null) {
            LocalDate today = today();
            charges.insert(notice.leaseId(), ChargeType.DUNNING_FEE, null, ChargeOrigin.CORRECTION,
                    notice.noticeDate(), notice.noticeDate(), notice.fee().negate(), today, null);
        }
        return get(id);
    }

    /** Several letters as one PDF, e.g. for printing. */
    @Transactional(readOnly = true)
    List<Long> letterDocuments(List<Long> ids) {
        List<Long> documentIds = new ArrayList<>();
        for (long id : ids) {
            Notice notice = get(id);
            if (notice.documentId() != null) {
                documentIds.add(notice.documentId());
            }
        }
        return documentIds;
    }

    static byte[] merge(List<byte[]> pdfs) {
        return PdfRenderer.merge(pdfs);
    }

    /** Overdue charges of the lease: due before today, open amount after corrections. */
    private List<Overdue> overdue(Debtor debtor, LocalDate today) {
        Map<Long, LocalDate> periods = new HashMap<>();
        charges.periodsOf(debtor).forEach(periods::put);
        List<Overdue> overdue = new ArrayList<>();
        for (OpenCharge charge : payments.openCharges(debtor)) {
            if (charge.open().signum() > 0 && charge.dueDate().isBefore(today)) {
                overdue.add(new Overdue(charge.chargeId(), charge.type(), charge.dueDate(),
                        periods.get(charge.chargeId()), charge.open()));
            }
        }
        return overdue;
    }

    /** Who receives a notice: tenants of a lease or owners of a unit account, with the place. */
    record Payer(String reference, List<String> names, List<String> unitNames, long propertyId, Long unitId) {

        @Override
        public String toString() {
            return "Payer[reference=" + reference + ", redacted]";
        }
    }

    private Payer payer(Debtor debtor, LocalDate day) {
        if (debtor.isLease()) {
            LeasePayer lease = leases.payers(List.of(debtor.id())).get(debtor.id());
            long propertyId = dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(debtor.id()))
                    .fetchSingle(LEASE.PROPERTY_ID);
            return new Payer(lease.reference(), lease.tenantNames(), lease.unitNames(), propertyId, null);
        }
        return notices.unitAccountPayer(debtor.id(), day);
    }

    private byte[] letter(Debtor debtor, Payer payer, Level level, List<Overdue> overdue, BigDecimal total,
            LocalDate today, LocalDate deadline) {
        var property = dsl.select(PROPERTY.ID, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.CITY)
                .from(PROPERTY).where(PROPERTY.ID.eq(payer.propertyId())).fetchSingle();
        String organization = dsl.select(ORGANIZATION.NAME).from(ORGANIZATION).fetchOne(ORGANIZATION.NAME);
        ManagedBankAccount account = accounts.findAll().stream()
                .filter(a -> a.propertyIds().contains(property.value1())).findFirst()
                .or(() -> accounts.findAll().stream().findFirst()).orElse(null);
        Map<Long, Charge> details = new HashMap<>();
        for (Overdue o : overdue) {
            charges.find(debtor, o.chargeId()).ifPresent(c -> details.put(c.id(), c));
        }
        DateTimeFormatter dates = DocumentLanguage.format().dates();
        List<Map<String, String>> rows = new ArrayList<>();
        for (Overdue o : overdue) {
            Charge c = details.get(o.chargeId());
            String item = c.type() == ChargeType.RENT
                    ? text("component." + c.rentComponentType().name())
                    : (c.description() != null ? c.description() : text("type." + c.type().name()));
            rows.add(Map.of(
                    "item", item,
                    "period", c.periodFrom().equals(c.periodTo()) ? dates.format(c.periodFrom())
                            : dates.format(c.periodFrom()) + " – " + dates.format(c.periodTo()),
                    "due", dates.format(c.dueDate()),
                    "amount", money(o.open())));
        }
        // A unit account's letter goes to the owner's address, the property's only if no owner has one (decision 613).
        List<String> address = (debtor.isLease() ? Optional.<List<String>>empty()
                : notices.unitAccountAddress(debtor.id(), today))
                .orElse(List.of(property.value2() + " " + property.value3(),
                        property.value4() + " " + property.value5()));
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("organization", organization);
        variables.put("tenants", String.join(", ", payer.names()));
        variables.put("street", address.get(0));
        variables.put("city", address.get(1));
        variables.put("units", String.join(", ", payer.unitNames()));
        variables.put("reference", payer.reference());
        variables.put("date", DocumentLanguage.format().longDate(today));
        // Dates in running text are spelled out in English (decision 164).
        variables.put("deadline", DocumentLanguage.format().longDate(deadline));
        variables.put("title", level.name());
        variables.put("rows", rows);
        variables.put("subtotal", money(total));
        variables.put("fee", level.fee().signum() > 0 ? money(level.fee()) : null);
        variables.put("total", money(total.add(level.fee())));
        variables.put("account", account == null ? null : Map.of("name", account.name(), "iban",
                account.iban().replaceAll("(.{4})", "$1 ").strip()));
        Map<String, String> texts = texts(level.level());
        variables.put("text", texts);
        List<InfoRow> info = new ArrayList<>();
        info.add(InfoRow.date(DocumentLanguage.format().longDate(today), DocumentLanguage.locale()));
        if (payer.reference() != null) {
            info.add(new InfoRow(texts.get("reference"), payer.reference()));
        }
        info.add(new InfoRow(texts.get("units"), String.join(", ", payer.unitNames())));
        List<String> recipient = List.of(String.join(", ", payer.names()), address.get(0), address.get(1));
        return templates.render(DocumentType.DUNNING_LETTER, variables, DocumentLanguage.locale(),
                frames.letter(recipient, info, DocumentLanguage.locale()));
    }

    private Map<String, String> texts(int level) {
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("salutation", "intro", "table.item", "table.period", "table.due", "table.amount",
                "subtotal", "fee", "total", "account", "reference", "closing", "regards", "units")) {
            texts.put(key.replace(".", "_"), text(key));
        }
        texts.put("request", text("request." + level));
        return texts;
    }

    private String text(String key) {
        return messages.getMessage("dunning." + key, null, DocumentLanguage.locale());
    }

    private static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** A date in tables and short fields, in the language of the document (requirement 057). */
    private static String date(LocalDate date) {
        return DocumentLanguage.format().date(date);
    }
}
