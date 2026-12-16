package org.opentenancy.metering;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.metering.MeteringRepository.Candidate;
import org.opentenancy.metering.MeteringRepository.Information;
import org.opentenancy.metering.MeteringRepository.LeaseUnit;
import org.opentenancy.metering.MeteringRepository.Recipient;
import org.opentenancy.metering.MeteringRepository.UnitMonth;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The monthly consumption information to tenants (§ 6a HeizkostenV, requirement 183, decisions 524–525): one PDF per
 * lease and unit and month, shared in the portal (which notifies the tenants), otherwise emailed, otherwise left for
 * the collected letters.
 */
@Service
public class ConsumptionInformationService {

    private static final Logger LOG = LoggerFactory.getLogger(ConsumptionInformationService.class);
    /** Months shown in charts and the portal. */
    static final int MONTHS_SHOWN = 24;

    enum Channel {
        PORTAL, EMAIL, LETTER
    }

    /** The months of a unit, newest first, with the information sent. */
    record UnitConsumption(List<UnitMonth> months, List<Information> information) {
    }

    /** What the portal shows of a lease's unit. */
    public record TenantMonth(long leaseId, long unitId, String unitName, MonthlyInformation information,
            Long documentId) {
    }

    private final MeteringRepository repository;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final PdfRenderer pdf;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final Clock clock;

    ConsumptionInformationService(MeteringRepository repository, DocumentArchive documents, EmailDispatch emails,
            CorrespondenceLanguages languages, PdfRenderer pdf, LetterFrames frames, MessageSource messages,
            Clock clock) {
        this.repository = repository;
        this.documents = documents;
        this.emails = emails;
        this.languages = languages;
        this.pdf = pdf;
        this.frames = frames;
        this.messages = messages;
        this.clock = clock;
    }

    /** The month the information is about: the previous one. */
    YearMonth currentPeriod() {
        return YearMonth.now(clock).minusMonths(1);
    }

    /**
     * Creates the information of the month for every unit with data whose lease got none yet (decision 525). Returns
     * the number created per channel.
     */
    @Transactional
    Map<Channel, Integer> generate(YearMonth period) {
        Map<Channel, Integer> created = new EnumMap<>(Channel.class);
        for (Candidate candidate : repository.candidates(period)) {
            Channel channel = generate(candidate, period);
            if (channel != null) {
                created.merge(channel, 1, Integer::sum);
            }
        }
        if (!created.isEmpty()) {
            LOG.info("Consumption information {}: {}", period, created);
        }
        return created;
    }

    /**
     * The months the nightly job looks at: the previous one, and the two before it for data that arrived late – but
     * only from the first month on that has any information, so that nobody gets letters about the time before.
     */
    @Transactional(readOnly = true)
    List<YearMonth> openPeriods() {
        YearMonth current = currentPeriod();
        YearMonth first = repository.firstInformation().orElse(current);
        return Stream.of(current.minusMonths(2), current.minusMonths(1), current)
                .filter(period -> period.equals(current) || !period.isBefore(first)).toList();
    }

    /** The units with data whose lease got no information about the month yet. */
    @Transactional(readOnly = true)
    List<Candidate> candidates(YearMonth period) {
        return repository.candidates(period);
    }

    /** The information of one unit; the nightly job does each by itself. Null when there is nothing to tell. */
    @Transactional
    Channel generate(Candidate candidate, YearMonth period) {
        MonthlyInformation information = MonthlyInformation.of(period,
                repository.unitMonths(candidate.unitId(), period.minusMonths(12)));
        if (information.empty()) {
            return null;
        }
        Channel channel = channel(candidate.leaseId(), period.atEndOfMonth());
        byte[] file = DocumentLanguage.call(languages.forLease(candidate.leaseId()),
                () -> render(candidate, information));
        String name = fileName(period, candidate.unitName());
        long documentId = documents.storeForLease(candidate.leaseId(), name, file, DocumentCategory.STATEMENT,
                description(candidate.leaseId(), period), channel == Channel.PORTAL);
        long id = repository.insertInformation(candidate.leaseId(), candidate.unitId(), period, channel.name(),
                documentId);
        if (channel == Channel.EMAIL) {
            DocumentLanguage.run(languages.forLease(candidate.leaseId()), () -> {
                Locale locale = DocumentLanguage.locale();
                emails.toLease(EmailSource.CONSUMPTION, id, candidate.leaseId(),
                        text(locale, "email.subject", monthName(period, locale)),
                        text(locale, "email.message", monthName(period, locale)), List.of(documentId));
            });
        }
        return channel;
    }

    private Channel channel(long leaseId, LocalDate day) {
        if (repository.portalUser(leaseId, day)) {
            return Channel.PORTAL;
        }
        return emails.reachable(leaseId, false) ? Channel.EMAIL : Channel.LETTER;
    }

    /** The information letters of the month that went to neither portal nor email, as one PDF to print. */
    @Transactional(readOnly = true)
    byte[] letters(YearMonth period) {
        List<byte[]> files = new ArrayList<>();
        for (Information information : repository.letters(period)) {
            files.add(documents.readGenerated(information.documentId()));
        }
        return files.isEmpty() ? null : PdfRenderer.merge(files);
    }

    /** The months of a unit for staff (chart, remark codes) and the information sent. */
    @Transactional(readOnly = true)
    UnitConsumption ofUnit(long unitId) {
        List<UnitMonth> months = repository.unitMonths(unitId, YearMonth.now(clock).minusMonths(MONTHS_SHOWN));
        return new UnitConsumption(months, repository.informationOfUnit(unitId));
    }

    /**
     * The information of the tenant's leases for the portal (requirement 183): per unit the months with data during
     * the lease, newest first.
     */
    @Transactional(readOnly = true)
    public List<TenantMonth> forTenant(Collection<Long> leaseIds) {
        if (leaseIds.isEmpty()) {
            return List.of();
        }
        Map<String, Long> sent = new HashMap<>();
        for (Information information : repository.informationOfLeases(leaseIds)) {
            if (!Channel.LETTER.name().equals(information.channel()) || information.documentId() != null) {
                sent.put(information.leaseId() + "/" + information.unitId() + "/" + information.period(),
                        information.documentId());
            }
        }
        YearMonth newest = YearMonth.now(clock).minusMonths(1);
        YearMonth oldest = newest.minusMonths(MONTHS_SHOWN - 1L);
        List<TenantMonth> result = new ArrayList<>();
        for (LeaseUnit unit : repository.leaseUnits(leaseIds)) {
            List<UnitMonth> months = repository.unitMonths(unit.unitId(), oldest.minusMonths(12));
            for (YearMonth period = newest; !period.isBefore(oldest); period = period.minusMonths(1)) {
                if (!during(unit, period)) {
                    continue;
                }
                MonthlyInformation information = MonthlyInformation.of(period, months);
                if (!information.empty()) {
                    result.add(new TenantMonth(unit.leaseId(), unit.unitId(), unit.unitName(), information,
                            sent.get(unit.leaseId() + "/" + unit.unitId() + "/" + period)));
                }
            }
        }
        return result;
    }

    /** Whether the lease ran on the last day of the month (the tenant of that day gets the month). */
    private static boolean during(LeaseUnit unit, YearMonth period) {
        LocalDate last = period.atEndOfMonth();
        return unit.start() != null && !unit.start().isAfter(last) && (unit.end() == null || !unit.end().isBefore(last));
    }

    private byte[] render(Candidate candidate, MonthlyInformation information) {
        Locale locale = DocumentLanguage.locale();
        LetterFormat format = DocumentLanguage.format();
        LocalDate today = LocalDate.now(clock);
        Recipient recipient = repository.recipient(candidate.leaseId(), information.period().atEndOfMonth());
        Map<String, Object> data = new HashMap<>();
        String month = monthName(information.period(), locale);
        data.put("title", text(locale, "title", month));
        data.put("intro", text(locale, "intro", candidate.unitName(), month));
        List<Map<String, Object>> lines = new ArrayList<>();
        for (MonthlyInformation.Line line : information.lines()) {
            Map<String, Object> row = new HashMap<>();
            row.put("service", text(locale, "service." + line.service().name()));
            row.put("unit", text(locale, "unit." + line.unitOfMeasure().name()));
            row.put("amount", line.errors() ? text(locale, "noValue") : amount(format, line.amount()));
            row.put("previousMonth", amount(format, line.previousMonth()));
            row.put("changeToPreviousMonth", percent(line.changeToPreviousMonth()));
            row.put("previousYear", amount(format, line.previousYear()));
            row.put("changeToPreviousYear", percent(line.changeToPreviousYear()));
            row.put("benchmark", amount(format, line.benchmark()));
            row.put("changeToBenchmark", percent(line.changeToBenchmark()));
            List<String> notes = new ArrayList<>();
            if (line.estimated()) {
                notes.add(text(locale, "note.estimated"));
            }
            if (line.errors()) {
                notes.add(text(locale, "note.errors"));
            }
            if (line.notConverted()) {
                notes.add(text(locale, "note.notConverted"));
            }
            if (line.converted()) {
                notes.add(text(locale, "note.converted"));
            }
            row.put("notes", notes);
            lines.add(row);
        }
        data.put("lines", lines);
        Map<String, String> labels = new HashMap<>();
        for (String key : List.of("service", "amount", "previousMonth", "previousYear", "benchmark", "change",
                "legal", "contact", "unitLabel")) {
            labels.put(key, text(locale, "label." + key));
        }
        data.put("label", labels);
        data.put("legal", text(locale, "legal"));
        data.put("contact", text(locale, "contact"));
        List<String> address = new ArrayList<>();
        address.add(recipient.names().isEmpty() ? recipient.propertyName() : String.join(", ", recipient.names()));
        address.add(recipient.street());
        address.add(recipient.city());
        List<InfoRow> info = List.of(InfoRow.date(format.longDate(today), locale),
                new InfoRow(labels.get("unitLabel"), candidate.unitName()));
        return pdf.render("consumption-information", data, locale, frames.letter(address, info, locale));
    }

    private String description(long leaseId, YearMonth period) {
        return DocumentLanguage.call(languages.forLease(leaseId),
                () -> text(DocumentLanguage.locale(), "title", monthName(period, DocumentLanguage.locale())));
    }

    static String fileName(YearMonth period, String unitName) {
        String unit = unitName == null ? "" : "-" + unitName.replaceAll("[^\\p{L}\\p{N}]+", "-");
        return "consumption-" + period + unit + ".pdf";
    }

    private static String monthName(YearMonth period, Locale locale) {
        return period.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + period.getYear();
    }

    private static String amount(LetterFormat format, BigDecimal value) {
        if (value == null) {
            return "–";
        }
        // Whole numbers without decimals, others with one (e.g. "412,5").
        return format.decimal(value, value.stripTrailingZeros().scale() > 0 ? 1 : 0);
    }

    private static String percent(Integer change) {
        return change == null ? "" : (change > 0 ? "+" : change < 0 ? "−" : "±") + Math.abs(change) + " %";
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage("consumption." + key, args, locale);
    }
}
