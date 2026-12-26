package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.condominium.CommunityStatementCalculator.LineResult;
import org.opentenancy.condominium.CommunityStatementCalculator.UnitLine;
import org.opentenancy.condominium.CommunityStatementRepository.Letterhead;
import org.opentenancy.condominium.CommunityStatementRepository.Statement;
import org.opentenancy.condominium.CommunityStatementRepository.UnitStatement;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.StatementResult.Warning;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.time.BusinessDays;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The total statement with asset report and the individual statements of the WEG annual statement (requirement
 * 030) as PDF, in the language of the organization (German for now).
 */
@Component
class CommunityStatementLetters {


    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final CommunityStatementRepository repository;
    private final Clock clock;

    CommunityStatementLetters(DocumentTemplates templates, LetterFrames frames, MessageSource messages,
            CommunityStatementRepository repository,
            Clock clock) {
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.repository = repository;
        this.clock = clock;
    }

    String heatingLabel() {
        return text("heating");
    }

    String feeLabel(String description) {
        return description == null || description.isBlank() ? text("fee") : description;
    }

    String chargeDescription(int year, boolean correction) {
        return text(correction ? "charge.correction" : "charge", String.valueOf(year));
    }

    String totalFileName(Statement statement) {
        return "Jahresabrechnung-" + statement.year() + "-" + statement.id() + ".pdf";
    }

    String unitFileName(Statement statement, UnitStatement unit) {
        return "Einzelabrechnung-" + statement.year() + "-" + unit.unitName().replaceAll("[^A-Za-z0-9-]", "_")
                + ".pdf";
    }

    /** Total statement: lines with keys, totals, the payments of the year, settlements per unit, asset report. */
    byte[] totalStatement(Statement statement, Community community, List<UnitStatement> units) {
        StatementResult result = statement.result();
        Map<String, Object> v = header(statement, community, text("total.title", String.valueOf(statement.year())));
        List<Map<String, String>> lines = new ArrayList<>();
        for (LineResult line : result.lines()) {
            Map<String, String> row = new HashMap<>();
            row.put("label", line.label());
            row.put("kind", text("kind." + line.kind()));
            row.put("key", String.join(", ", line.keys().stream().map(k -> text("key." + k)).toList()));
            row.put("amount", money(line.amount()));
            row.put("apportionable", money(line.apportionable()));
            lines.add(row);
        }
        v.put("lines", lines);
        v.put("allocatedTotal", money(result.allocatedTotal()));
        v.put("expenses", result.expenses().stream().map(e -> Map.of("costType", e.costTypeName(),
                "amount", money(e.amount()))).toList());
        v.put("expensesTotal", money(result.expenses().stream().map(StatementResult.Expense::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)));
        v.put("withdrawals", result.withdrawals().stream().map(w -> Map.of("reserve", w.reserveName(),
                "costType", w.costTypeName(), "date", date(w.paidDate()), "amount", money(w.amount())))
                .toList());
        List<Map<String, String>> unitRows = new ArrayList<>();
        for (UnitStatement u : units) {
            Map<String, String> row = new HashMap<>();
            row.put("unit", u.unitName());
            row.put("reference", u.reference() == null ? "" : u.reference());
            row.put("allocated", money(u.allocatedTotal()));
            row.put("due", money(u.advancesDue()));
            row.put("settlement", money(u.settlement()));
            unitRows.add(row);
        }
        v.put("units", unitRows);
        v.put("advancesDue", money(result.advancesDue()));
        v.put("settlement", money(result.settlement()));
        StatementResult.AssetReport assets = result.assets();
        v.put("reserves", assets.reserves().stream().map(r -> Map.of("name", r.name(), "opening", money(r.opening()),
                "contributions", money(r.contributions()), "withdrawals", money(r.withdrawals()),
                "closing", money(r.closing()))).toList());
        v.put("bank", assets.bank().stream().map(b -> Map.of("name", b.name(), "iban", b.iban(),
                "opening", money(b.opening()), "receipts", money(b.receipts()), "payments", money(b.payments()),
                "closing", money(b.closing()))).toList());
        v.put("bankTotal", money(assets.bankTotal()));
        v.put("claims", assets.claims().stream().map(c -> Map.of("reference", c.reference(), "unit", c.unitName(),
                "amount", money(c.total()))).toList());
        v.put("claimsTotal", money(assets.claimsTotal()));
        v.put("liabilities", assets.liabilities().stream().map(l -> Map.of("costType", l.costTypeName(),
                "vendor", l.vendorName() == null ? "" : l.vendorName(), "date", date(l.invoiceDate()),
                "amount", money(l.amount()))).toList());
        v.put("liabilitiesTotal", money(assets.liabilitiesTotal()));
        v.put("warnings", result.warnings().stream().map(Warning::code).distinct()
                .map(code -> messages.getMessage("weg.warning." + code, null, code, DocumentLanguage.locale())).toList());
        v.put("text", texts());
        return templates.render(DocumentType.COMMUNITY_STATEMENT, v, DocumentLanguage.locale(),
                frames.document(List.of(), DocumentLanguage.locale()));
    }

    /** Individual statement of a unit with apportionable share and § 35a labour costs. */
    byte[] unitStatement(Statement statement, Community community, UnitStatement unit, List<String> owners) {
        Map<String, Object> v = header(statement, community, text("unit.title", String.valueOf(statement.year())));
        v.put("owners", String.join("; ", owners));
        v.put("unit", unit.unitName());
        v.put("reference", unit.reference() == null ? "" : unit.reference());
        Map<String, LineResult> byId = new LinkedHashMap<>();
        statement.result().lines().forEach(l -> byId.put(l.id(), l));
        List<Map<String, String>> rows = new ArrayList<>();
        for (UnitLine line : unit.lines()) {
            LineResult total = byId.get(line.lineId());
            Map<String, String> row = new HashMap<>();
            row.put("label", total == null ? line.lineId() : total.label());
            row.put("key", total == null ? "" : String.join(", ", total.keys().stream()
                    .map(k -> text("key." + k)).toList()));
            row.put("total", total == null ? "" : money(total.amount()));
            row.put("basis", number(line.basis()) + " / " + number(line.totalBasis()));
            row.put("amount", money(line.amount()));
            rows.add(row);
        }
        v.put("lines", rows);
        v.put("allocated", money(unit.allocatedTotal()));
        v.put("due", money(unit.advancesDue()));
        v.put("paid", money(unit.advancesPaid()));
        v.put("settlement", money(unit.settlement().abs()));
        v.put("settlementText", text(unit.settlement().signum() < 0 ? "unit.credit" : "unit.additional"));
        v.put("dueDate", statement.settlementDueDate() == null ? null
                : text("unit.dueOn", date(statement.settlementDueDate())));
        v.put("apportionable", money(unit.apportionable()));
        v.put("laborCost", money(unit.laborCost()));
        v.put("formerOwners", unit.formerOwners().stream().map(f -> Map.of("reference", f.reference(),
                "owners", String.join("; ", f.owners()), "due", money(f.advancesDue()),
                "paid", money(f.advancesPaid()))).toList());
        v.put("text", texts());
        return templates.render(DocumentType.UNIT_STATEMENT, v, DocumentLanguage.locale(),
                frames.document(List.of(), DocumentLanguage.locale()));
    }

    private Map<String, Object> header(Statement statement, Community community, String title) {
        Letterhead head = repository.letterhead(community.propertyId());
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("organization", head.organization());
        v.put("community", community.name());
        v.put("propertyAddress", head.propertyAddress());
        v.put("title", title);
        v.put("period", "01.01." + statement.year() + " – 31.12." + statement.year());
        v.put("date", date(statement.finalizedAt() == null ? LocalDate.now(clock)
                : BusinessDays.dayOf(statement.finalizedAt())));
        v.put("draft", statement.status() == CommunityStatementRepository.Status.DRAFT);
        v.put("resolution", statement.resolutionDate() == null ? null : text("resolution",
                date(statement.resolutionDate()),
                statement.resolutionReference() == null ? "" : statement.resolutionReference()));
        return v;
    }

    private Map<String, String> texts() {
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("period", "draft", "lines", "line", "kindLabel", "keyLabel", "amount",
                "apportionableLabel", "allocatedTotal", "expenses", "expensesHint", "costType", "withdrawals",
                "reserve", "date", "settlements", "unitLabel", "reference", "allocated", "due", "settlementLabel",
                "assets", "reserves", "opening", "contributions", "withdrawn", "closing", "bank", "receipts",
                "payments", "claims", "claimsHint", "liabilities", "vendor", "total", "warnings", "owners",
                "basis", "yourShare", "paid", "paidHint", "taxTitle", "apportionableHint", "laborHint",
                "formerOwners", "formerHint", "regards")) {
            texts.put(key, text("text." + key));
        }
        return texts;
    }

    private String text(String key, String... args) {
        return messages.getMessage("weg." + key, args, DocumentLanguage.locale());
    }

    private static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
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
