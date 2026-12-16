package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.accounting.MonthlyOwnerReportRepository.BillLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.InspectionLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.LeaseLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.ListingLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.PayoutLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.ReportRow;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.Scope;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.TicketLine;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.UnitRef;
import org.opentenancy.accounting.MonthlyOwnerReportRepository.VacancyLine;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The monthly owner report (requirement 186, decisions 536–539): per owner of let units or rental properties and month
 * rent target and received, arrears, vacancy, tickets and their costs, bills, due inspections, re-lettings and payouts;
 * as PDF (adaptable template "Owner report") shared in the owner portal or – without portal access – sent by email.
 * Created on the 5th for the previous month; staff preview the current state and switch it off per owner.
 */
@Service
@Transactional
class MonthlyOwnerReportService {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** How the report reached the owner. */
    enum Delivery {
        PORTAL,
        EMAIL,
        NONE
    }

    /** The figures of one owned property or unit. */
    record Section(Scope scope, String title, List<LeaseLine> leases, List<VacancyLine> vacancy,
            List<TicketLine> tickets, List<BillLine> bills, BigDecimal billsTotal, BigDecimal billsShare,
            List<InspectionLine> inspections, List<ListingLine> listings, List<PayoutLine> payouts) {

        BigDecimal target() {
            return leases.stream().map(LeaseLine::target).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal received() {
            return leases.stream().map(LeaseLine::received).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal arrears() {
            return leases.stream().map(LeaseLine::arrears).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        int vacancyDays() {
            return vacancy.stream().mapToInt(VacancyLine::days).sum();
        }

        BigDecimal ticketCosts() {
            return tickets.stream().map(TicketLine::costs).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal payout() {
            return payouts.stream().map(PayoutLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    record Totals(BigDecimal target, BigDecimal received, BigDecimal arrears, int vacancyDays,
            BigDecimal ticketCosts, BigDecimal bills, BigDecimal payouts) {
    }

    /** The report of an owner and month. The owner's name is personal data. */
    record Report(long contactId, String ownerName, YearMonth period, List<Section> sections, Totals totals) {

        @Override
        public String toString() {
            return "Report[contactId=" + contactId + ", period=" + period + "]";
        }
    }

    /** An owner of the month in the staff list. */
    record Candidate(long contactId, String ownerName, List<String> properties, boolean switchedOff,
            boolean portalAccess, Optional<ReportRow> report) {

        @Override
        public String toString() {
            return "Candidate[contactId=" + contactId + "]";
        }
    }

    private final MonthlyOwnerReportRepository reports;
    private final OwnerReportRepository addresses;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The report reads figures, renders, stores and sends.
    MonthlyOwnerReportService(MonthlyOwnerReportRepository reports, OwnerReportRepository addresses,
            DocumentTemplates templates, LetterFrames frames, MessageSource messages, DocumentArchive documents,
            EmailDispatch emails, CorrespondenceLanguages languages, Clock clock) {
        this.reports = reports;
        this.addresses = addresses;
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.documents = documents;
        this.emails = emails;
        this.languages = languages;
        this.clock = clock;
    }

    YearMonth previousMonth() {
        return YearMonth.now(clock.withZone(BERLIN)).minusMonths(1);
    }

    // Staff

    @Transactional(readOnly = true)
    List<Candidate> candidates(YearMonth period) {
        Map<Long, List<Scope>> owners = byOwner(reports.scopes(period, null));
        Set<Long> off = reports.switchedOff(owners.keySet());
        List<Candidate> candidates = new ArrayList<>();
        owners.forEach((contact, scopes) -> candidates.add(new Candidate(contact, scopes.getFirst().ownerName(),
                scopes.stream().map(Scope::propertyName).distinct().toList(), off.contains(contact),
                reports.hasPortalAccess(contact), reports.report(contact, period.atDay(1)))));
        return candidates;
    }

    @Transactional(readOnly = true)
    boolean enabled() {
        return reports.organizationEnabled();
    }

    void setEnabled(boolean enabled) {
        reports.setOrganizationEnabled(enabled);
    }

    void setMonthlyReport(long contactId, boolean enabled) {
        if (!reports.setMonthlyReport(contactId, enabled)) {
            throw notFound();
        }
    }

    /** The report of the owner and month as of now (the preview before the 5th). */
    @Transactional(readOnly = true)
    Report report(long contactId, YearMonth period) {
        List<Scope> scopes = reports.scopes(period, contactId);
        if (scopes.isEmpty()) {
            throw notFound();
        }
        return build(contactId, period, scopes);
    }

    @Transactional(readOnly = true)
    byte[] preview(long contactId, YearMonth period) {
        Report report = report(contactId, period);
        return DocumentLanguage.call(languages.forContact(contactId), () -> render(report));
    }

    /**
     * Creates the missing reports of the month (decision 538): owners switched off get none, a report exists once per
     * owner and month. Returns the number created.
     */
    int create(YearMonth period) {
        return ownersWithoutReport(period).stream().mapToInt(owner -> {
            create(owner, period);
            return 1;
        }).sum();
    }

    /** The owners of the month who want a report and have none yet. */
    @Transactional(readOnly = true)
    List<Long> ownersWithoutReport(YearMonth period) {
        Set<Long> owners = byOwner(reports.scopes(period, null)).keySet();
        Set<Long> off = reports.switchedOff(owners);
        return owners.stream()
                .filter(owner -> !off.contains(owner) && reports.report(owner, period.atDay(1)).isEmpty()).toList();
    }

    /** Creates and delivers the report of one owner; the monthly job does each by itself. */
    Delivery create(long contactId, YearMonth period) {
        return deliver(build(contactId, period, reports.scopes(period, contactId)));
    }

    /** Stores the PDF with the owner; shared in the portal, or emailed to owners without portal access (decision 539). */
    private Delivery deliver(Report report) {
        return DocumentLanguage.call(languages.forContact(report.contactId()), () -> {
            byte[] pdf = render(report);
            boolean portal = reports.hasPortalAccess(report.contactId());
            String title = text("document", monthName(report.period()));
            long document = documents.storeForContact(report.contactId(),
                    text("fileName", report.period().toString()) + ".pdf", pdf, DocumentCategory.STATEMENT, title,
                    portal);
            Delivery delivery = portal ? Delivery.PORTAL
                    : emails.reachable(report.contactId(), true) ? Delivery.EMAIL : Delivery.NONE;
            long id = reports.insert(report.contactId(), report.period().atDay(1), document, delivery.name());
            if (delivery == Delivery.EMAIL) {
                emails.toContact(EmailSource.OWNER_REPORT, id, report.contactId(),
                        text("email.subject", monthName(report.period())),
                        text("email.text", monthName(report.period())), List.of(document));
            }
            return delivery;
        });
    }

    // Figures

    private Report build(long contactId, YearMonth period, List<Scope> scopes) {
        List<Section> sections = new ArrayList<>();
        for (Scope scope : scopes) {
            List<UnitRef> units = reports.units(scope);
            List<BillLine> bills = reports.bills(scope);
            BigDecimal billsTotal = bills.stream().map(BillLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal billsShare = scope.wholeProperty() && scope.shareDenominator() > 0
                    ? billsTotal.multiply(BigDecimal.valueOf(scope.shareNumerator()))
                            .divide(BigDecimal.valueOf(scope.shareDenominator()), 2, RoundingMode.HALF_UP)
                    : billsTotal;
            String title = scope.wholeProperty() ? scope.propertyName()
                    : scope.propertyName() + " – " + units.stream().map(UnitRef::name).findFirst().orElse("");
            sections.add(new Section(scope, title, reports.leases(scope, units), reports.vacancy(scope, units),
                    reports.tickets(scope), bills, billsTotal, billsShare,
                    reports.inspections(scope, period.atEndOfMonth()), reports.listings(scope, units),
                    reports.payouts(scope)));
        }
        Totals totals = new Totals(
                sections.stream().map(Section::target).reduce(BigDecimal.ZERO, BigDecimal::add),
                sections.stream().map(Section::received).reduce(BigDecimal.ZERO, BigDecimal::add),
                sections.stream().map(Section::arrears).reduce(BigDecimal.ZERO, BigDecimal::add),
                sections.stream().mapToInt(Section::vacancyDays).sum(),
                sections.stream().map(Section::ticketCosts).reduce(BigDecimal.ZERO, BigDecimal::add),
                sections.stream().map(Section::billsShare).reduce(BigDecimal.ZERO, BigDecimal::add),
                sections.stream().map(Section::payout).reduce(BigDecimal.ZERO, BigDecimal::add));
        return new Report(contactId, scopes.getFirst().ownerName(), period, sections, totals);
    }

    private static Map<Long, List<Scope>> byOwner(List<Scope> scopes) {
        Map<Long, List<Scope>> owners = new LinkedHashMap<>();
        scopes.forEach(s -> owners.computeIfAbsent(s.ownerContactId(), k -> new ArrayList<>()).add(s));
        return owners;
    }

    // PDF

    private byte[] render(Report report) {
        Scope first = report.sections().getFirst().scope();
        var a = addresses.addresses(first.propertyId(), report.contactId());
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("title", text("title", monthName(report.period())));
        v.put("organization", a.organization());
        v.put("ownerName", a.ownerName());
        v.put("period", monthName(report.period()));
        v.put("intro", text("intro", monthName(report.period())));
        Totals t = report.totals();
        Map<String, String> totals = new HashMap<>();
        totals.put("target", money(t.target()));
        totals.put("received", money(t.received()));
        totals.put("arrears", money(t.arrears()));
        totals.put("vacancyDays", String.valueOf(t.vacancyDays()));
        totals.put("ticketCosts", money(t.ticketCosts()));
        totals.put("bills", money(t.bills()));
        totals.put("payouts", money(t.payouts()));
        v.put("totals", totals);
        List<Map<String, Object>> sections = new ArrayList<>();
        for (Section s : report.sections()) {
            Map<String, Object> section = new HashMap<>();
            section.put("title", s.title());
            Scope scope = s.scope();
            section.put("share", scope.wholeProperty() && scope.shareDenominator() > 1
                    ? text("share", scope.shareNumerator() + "/" + scope.shareDenominator()) : null);
            section.put("days", scope.from().getDayOfMonth() != 1
                    || !scope.to().equals(report.period().atEndOfMonth())
                    ? text("days", date(scope.from()), date(scope.to())) : null);
            section.put("leases", s.leases().stream().map(l -> Map.of("lease", l.reference(), "units", l.units(),
                    "target", money(l.target()), "received", money(l.received()),
                    "arrears", l.arrears().signum() == 0 ? "" : money(l.arrears()))).toList());
            section.put("vacancy", s.vacancy().stream().map(x -> Map.of("unit", x.unit(),
                    "days", text("vacancyDays", String.valueOf(x.days())))).toList());
            section.put("tickets", s.tickets().stream().map(x -> Map.of("number", "T-" + String.format("%06d",
                    x.number()), "title", x.title(), "status", text("ticketStatus." + x.status()),
                    "costs", x.costs().signum() == 0 ? "" : money(x.costs()))).toList());
            section.put("bills", s.bills().stream().map(x -> Map.of("date", date(x.date()),
                    "costType", x.costType() == null ? "" : x.costType(),
                    "description", x.description() == null ? "" : x.description(),
                    "amount", money(x.amount()))).toList());
            section.put("billsTotal", money(s.billsTotal()));
            section.put("billsShare", scope.wholeProperty() && scope.shareDenominator() > 1
                    ? money(s.billsShare()) : null);
            section.put("inspections", s.inspections().stream().map(x -> Map.of("name", x.name(),
                    "place", x.place() == null ? "" : x.place(), "due", date(x.due()))).toList());
            section.put("listings", s.listings().stream().map(x -> Map.of("title", x.title() == null ? x.unit()
                    : x.title(), "unit", x.unit(), "status", text("listingStatus." + x.status()),
                    "date", x.letOn() != null ? date(x.letOn()) : x.availableFrom() == null ? ""
                            : date(x.availableFrom()))).toList());
            section.put("payouts", s.payouts().stream().map(x -> Map.of("date", date(x.date()),
                    "amount", money(x.amount()))).toList());
            sections.add(section);
        }
        v.put("sections", sections);
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("summary", "target", "received", "arrears", "vacancyDaysTotal", "ticketCosts",
                "bills", "payouts", "rent", "lease", "units", "vacancy", "tickets", "ticket", "status", "costs",
                "date", "costType", "description", "amount", "billsTotal", "billsShare", "inspections", "inspection",
                "place", "due", "listings", "listing", "noLeases", "noVacancy", "noTickets", "noBills",
                "noInspections", "noListings", "noPayouts", "footer")) {
            texts.put(key, text("label." + key));
        }
        v.put("text", texts);
        List<String> recipient = new ArrayList<>();
        recipient.add(a.ownerName());
        recipient.addAll(a.ownerAddress());
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), BERLIN);
        return templates.render(DocumentType.OWNER_REPORT, v, DocumentLanguage.locale(), frames.letter(recipient,
                List.of(InfoRow.date(date(today), DocumentLanguage.locale())), DocumentLanguage.locale()));
    }

    private String monthName(YearMonth period) {
        Locale locale = DocumentLanguage.locale();
        return period.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + period.getYear();
    }

    private String text(String key, String... args) {
        return messages.getMessage("ownerReport." + key, args, DocumentLanguage.locale());
    }

    private static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
    }

    private static String date(LocalDate date) {
        return DocumentLanguage.format().date(date);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
