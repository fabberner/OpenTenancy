package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.MeetingRepository.Meeting;
import org.opentenancy.condominium.MeetingRepository.Resolution;
import org.opentenancy.condominium.MeetingRepository.WrittenResolution;
import org.opentenancy.condominium.MeetingService.Details;
import org.opentenancy.condominium.MeetingService.ItemView;
import org.opentenancy.condominium.MeetingService.UnitView;
import org.opentenancy.condominium.VoteCounter.Majority;
import org.opentenancy.condominium.VoteCounter.Principle;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Invitation, minutes and resolution register of WEG meetings (requirement 031) as PDF, and the texts of their
 * emails, in the language of the organization (German for now).
 */
@Component
class MeetingLetters {


    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final CommunityStatementRepository statements;
    private final Clock clock;

    MeetingLetters(DocumentTemplates templates, LetterFrames frames, MessageSource messages,
            CommunityStatementRepository statements, Clock clock) {
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.statements = statements;
        this.clock = clock;
    }

    byte[] invitation(Details d) {
        Map<String, Object> v = header(d.community(), text("invitation.title"));
        v.put("intro", text("invitation.intro", kind(d.meeting()), time(d.meeting().startsAt()), d.meeting().place()));
        v.put("online", d.meeting().online() ? text("invitation.online") : null);
        v.put("items", items(d, false));
        v.put("proxy", text("invitation.proxy"));
        v.put("text", texts());
        return templates.render(DocumentType.MEETING_INVITATION, v, DocumentLanguage.locale(),
                frames.document(List.of(InfoRow.date((String) v.get("date"), DocumentLanguage.locale())),
                        DocumentLanguage.locale()));
    }

    byte[] minutes(Details d) {
        Map<String, Object> v = header(d.community(), text("minutes.title"));
        Meeting m = d.meeting();
        v.put("intro", text("minutes.intro", kind(m), time(m.startsAt()), m.place()));
        v.put("chair", m.chairName() == null ? "" : m.chairName());
        v.put("writer", m.minutesWriter() == null ? "" : m.minutesWriter());
        List<Map<String, String>> attendance = new ArrayList<>();
        for (UnitView unit : d.units()) {
            Map<String, String> row = new HashMap<>();
            row.put("unit", unit.unit().name());
            row.put("share", number(unit.unit().share()));
            row.put("owners", String.join("; ", unit.owners().stream().map(MeetingRepository.Owner::name).toList()));
            row.put("mode", unit.attendance() == null ? text("mode.ABSENT")
                    : text("mode." + unit.attendance().mode().name())
                            + (unit.attendance().proxyHolder() == null ? "" : ": " + unit.attendance().proxyHolder()));
            attendance.add(row);
        }
        v.put("attendance", attendance);
        v.put("represented", text("minutes.represented", number(d.representedShares()), number(d.totalShares())));
        v.put("items", items(d, true));
        v.put("signatures", text("minutes.signatures"));
        v.put("text", texts());
        return templates.render(DocumentType.MEETING_MINUTES, v, DocumentLanguage.locale(),
                frames.document(List.of(), DocumentLanguage.locale()));
    }

    byte[] register(Community community, List<Resolution> resolutions) {
        Map<String, Object> v = header(community, text("register.title"));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Resolution r : resolutions.reversed()) {
            Map<String, Object> row = new HashMap<>();
            row.put("number", String.valueOf(r.number()));
            row.put("date", date(r.resolvedOn()));
            row.put("kind", text("kind." + r.kind().name()));
            row.put("title", r.title());
            row.put("wording", r.wording());
            row.put("result", text("result." + r.result().name()) + (r.voteSummary() == null ? ""
                    : " – " + r.voteSummary()));
            row.put("annotations", r.annotations().stream().map(a -> date(a.date()) + " "
                    + text("annotation." + a.kind().name()) + ": " + a.text()).toList());
            rows.add(row);
        }
        v.put("resolutions", rows);
        v.put("text", texts());
        return templates.render(DocumentType.RESOLUTION_REGISTER, v, DocumentLanguage.locale(),
                frames.document(List.of(), DocumentLanguage.locale()));
    }

    String invitationFileName(Meeting m) {
        return "Einladung-Eigentuemerversammlung-" + day(m.startsAt()) + ".pdf";
    }

    String minutesFileName(Meeting m) {
        return "Protokoll-Eigentuemerversammlung-" + day(m.startsAt()) + ".pdf";
    }

    String invitationSubject(Meeting m) {
        return text("invitation.subject", date(day(m.startsAt())));
    }

    String invitationText(Meeting m) {
        return text("invitation.email", kind(m), time(m.startsAt()), m.place());
    }

    String writtenSubject(WrittenResolution w) {
        return text("written.subject", w.title());
    }

    String writtenText(WrittenResolution w) {
        return text("written.email", w.title(), w.proposal());
    }

    /** "Beschluss Nr. 3 vom 10.05.2027", the reference on budgets, statements and levies. */
    String reference(Resolution r) {
        return text("reference", String.valueOf(r.number()), date(r.resolvedOn()));
    }

    /** E.g. "Ja 2, Nein 1, Enthaltungen 0 (Kopfprinzip, einfache Mehrheit)". */
    String voteSummary(VoteCounter.Result result, Principle principle, Majority majority, boolean totals) {
        String summary = text("summary", number(result.yes()), number(result.no()), number(result.abstain()),
                text("principle." + principle.name()), text("majority." + majority.name()));
        if (result.invalid().signum() > 0) {
            summary += " " + text("summary.invalid", number(result.invalid()));
        }
        return totals ? summary + " " + text("summary.totals") : summary;
    }

    private List<Map<String, Object>> items(Details d, boolean results) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ItemView item : d.items()) {
            Map<String, Object> row = new HashMap<>();
            var data = item.item().data();
            row.put("position", "TOP " + item.item().position());
            row.put("title", data.title());
            row.put("explanation", data.explanation());
            row.put("proposal", data.proposal());
            row.put("majority", data.kind() == MeetingRepository.ItemKind.RESOLUTION
                    ? text("majority." + data.majority().name()) : text("information"));
            row.put("attachment", data.statementId() == null ? null : text("invitation.statementAttached"));
            // Items without vote (information, not voted) have no result in the minutes.
            row.put("result", null);
            row.put("number", null);
            if (results && item.result() != null) {
                Principle principle = Principle.valueOf(d.community().votingPrinciple().name());
                row.put("result", (item.result().accepted() ? text("result.ACCEPTED") : text("result.REJECTED"))
                        + " – " + voteSummary(item.result(), principle, data.majority(), item.item().totals() != null));
                row.put("number", item.resolution() == null ? null
                        : text("registered", String.valueOf(item.resolution().number())));
            }
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> header(Community community, String title) {
        CommunityStatementRepository.Letterhead head = statements.letterhead(community.propertyId());
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("organization", head.organization());
        v.put("community", community.name());
        v.put("propertyAddress", head.propertyAddress());
        v.put("title", title);
        v.put("date", date(LocalDate.now(clock)));
        return v;
    }

    private Map<String, String> texts() {
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("agenda", "proposal", "majorityLabel", "attendance", "unit", "share", "owners",
                "mode", "chair", "writer", "number", "date", "kind", "title", "result", "annotations", "regards",
                "none")) {
            texts.put(key, text("text." + key));
        }
        return texts;
    }

    private String kind(Meeting m) {
        return text("meetingKind." + m.kind().name());
    }

    private String time(OffsetDateTime at) {
        return times().format(at.atZoneSameInstant(clock.getZone()));
    }

    /** Date and time of a meeting: "01.04.2027, 18:00 Uhr" or "01/04/2027, 18:00". */
    private static DateTimeFormatter times() {
        return DocumentLanguage.current() == Language.EN
                ? DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", DocumentLanguage.locale())
                : DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm 'Uhr'", DocumentLanguage.locale());
    }

    private LocalDate day(OffsetDateTime at) {
        return at.atZoneSameInstant(clock.getZone()).toLocalDate();
    }

    private String text(String key, String... args) {
        return messages.getMessage("meeting." + key, args, DocumentLanguage.locale());
    }

    private static String number(BigDecimal value) {
        NumberFormat format = NumberFormat.getNumberInstance(DocumentLanguage.locale());
        format.setMaximumFractionDigits(4);
        return format.format(value);
    }

    /** A date in tables and short fields, in the language of the document (requirement 057). */
    private static String date(LocalDate date) {
        return DocumentLanguage.format().date(date);
    }
}
