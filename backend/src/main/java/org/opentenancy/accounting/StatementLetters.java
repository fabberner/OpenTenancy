package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.StatementRepository.LetterContext;
import org.opentenancy.accounting.StatementRepository.LineRow;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.tenancy.LeasePayer;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The letter of a utility statement (requirement 016) with the minimum content required by case law: landlord and
 * tenant, property and units, billing and usage period, per cost type total costs, key, total basis, the tenant's
 * basis and share, total, prepayments, balance with due date and bank account, § 35a labour costs.
 */
@Component
class StatementLetters {


    /** The portal help that explains the statement to tenants (requirement 136). */
    static final String PORTAL_HELP_PATH = "/portal/help/portal-utility-statement";

    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final String publicUrl;

    StatementLetters(DocumentTemplates templates, LetterFrames frames, MessageSource messages,
            @org.springframework.beans.factory.annotation.Value("${app.public-url}") String publicUrl) {
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * The sentence with the link to the explanation in the portal help (requirement 148, decision 389); only for
     * tenants with a portal account, who can open it.
     */
    String portalHelp(boolean tenantsHavePortal) {
        return tenantsHavePortal ? text("layout.portalHelp", publicUrl + PORTAL_HELP_PATH) : null;
    }

    /**
     * Everything a letter shows: the computed content of the layout (requirement 075), the scopes of bills, the
     * address and the legal frame.
     */
    record Letter(StatementLetterData.Input data, Map<String, String> scopes, LetterContext context,
            LocalDate dueDate, UtilityStatementLaw law) {

        StatementRow statement() {
            return data.statement();
        }

        List<LineRow> lines() {
            return data.lines();
        }

        LeasePayer lease() {
            return data.lease();
        }

        LocalDate date() {
            return data.date();
        }

        HeatingCostCalculator.Steps heating() {
            return data.heating();
        }
    }

    /**
     * Checks the templates of the letters before the first one (requirement 217, L41): the utility statement, for
     * emails the accompanying text, and the letter layout.
     */
    void requireUsable(boolean email) {
        templates.requireUsable(DocumentType.UTILITY_STATEMENT);
        if (email) {
            templates.requireUsable(DocumentType.EMAIL_DOCUMENT);
        }
        frames.requireUsable();
    }

    byte[] render(Letter letter) {
        StatementRow s = letter.statement();
        BigDecimal balance = s.balance();
        Map<String, Object> variables = new LinkedHashMap<>();
        LetterContext context = letter.context();
        StatementLetterData.Input data = letter.data();
        variables.put("organization", context.organization());
        variables.put("tenants", String.join(", ", letter.lease().tenantNames()));
        variables.put("street", context.street() + " " + context.houseNumber());
        variables.put("city", context.zipCode() + " " + context.city());
        variables.put("units", String.join(", ", letter.lease().unitNames()));
        variables.put("reference", letter.lease().reference());
        variables.put("date", date(letter.date()));
        variables.put("title", text("title", String.valueOf(data.runFrom().getYear()))
                + (s.statementVersion() > 1 ? " – " + text("correction", String.valueOf(s.statementVersion())) : ""));
        variables.put("billingPeriod", date(data.runFrom()) + " – " + date(data.runTo()));
        variables.put("usagePeriod", date(s.periodFrom()) + " – " + date(s.periodTo()));
        variables.put("totalCosts", money(s.totalCosts()));
        variables.put("prepayments", money(s.totalPrepayments()));
        variables.put("balance", money(balance.abs()));
        variables.put("additional", balance.signum() > 0);
        variables.put("credit", balance.signum() < 0);
        variables.put("dueDate", DocumentLanguage.format().longDate(letter.dueDate()));
        variables.put("laborCost", letter.law().laborCostSection() && s.laborCost().signum() > 0
                ? money(s.laborCost()) : null);
        variables.put("direct", letter.lines().stream().anyMatch(l -> l.key() == AllocationKey.DIRECT));
        variables.put("prepayment", s.acceptedPrepayment() == null ? null : money(s.acceptedPrepayment()));
        variables.put("account", data.account() == null ? null : Map.of("name", data.account().name(), "iban",
                data.account().iban().replaceAll("(.{4})", "$1 ").strip()));
        variables.put("heating", heating(letter));
        variables.put("portalHelp", portalHelp(data.portal()));
        // The layout of requirement 075; "rows" are the statement positions (with the old fields for changed
        // templates of the old layout).
        variables.putAll(StatementLetterData.build(data, DocumentLanguage.format(),
                (key, args) -> text(key, Arrays.stream(args).map(String::valueOf).toArray(String[]::new))));
        Map<String, String> texts = texts();
        variables.put("text", texts);
        List<InfoRow> info = new ArrayList<>();
        info.add(InfoRow.date(DocumentLanguage.format().longDate(letter.date()), DocumentLanguage.locale()));
        if (letter.lease().reference() != null) {
            info.add(new InfoRow(texts.get("reference"), letter.lease().reference()));
        }
        List<String> recipient = List.of(String.join(", ", letter.lease().tenantNames()),
                context.street() + " " + context.houseNumber(), context.zipCode() + " " + context.city());
        return templates.render(DocumentType.UTILITY_STATEMENT, variables, DocumentLanguage.locale(),
                frames.letter(recipient, info, DocumentLanguage.locale()));
    }

    /**
     * The basis in words: per-day keys as average value with days ("50,00 m² für 181 von 365 Tagen, gesamt
     * 200,00 m²"), consumption as amounts, DIRECT as reference to the metering service.
     */
    String basis(LineRow line, long periodDays) {
        String unit = text("unit." + line.key().name());
        return switch (line.key()) {
            case DIRECT -> text("basis.direct");
            case HEATING_COSTS -> text("basis.heating");
            case CONSUMPTION -> text("basis.consumption", number(line.basis(), 3), number(line.totalBasis(), 3));
            default -> {
                BigDecimal perDay = line.days() == 0 ? BigDecimal.ZERO
                        : line.basis().divide(BigDecimal.valueOf(line.days()), 4, RoundingMode.HALF_UP);
                BigDecimal totalPerDay = line.totalBasis().divide(BigDecimal.valueOf(periodDays), 4,
                        RoundingMode.HALF_UP);
                yield text("basis.days", number(perDay, 2) + " " + unit, String.valueOf(line.days()),
                        String.valueOf(periodDays), number(totalPerDay, 2) + " " + unit);
            }
        };
    }

    /**
     * The heating section (requirement 028): how the costs were split and what the tenant's share consists of, in
     * sentences; empty without a heating line.
     */
    List<String> heating(Letter letter) {
        HeatingCostCalculator.Steps steps = letter.heating();
        LineRow line = letter.lines().stream().filter(l -> l.key() == AllocationKey.HEATING_COSTS && l.heating() != null)
                .findFirst().orElse(null);
        if (steps == null || line == null) {
            return List.of();
        }
        StatementCalculator.HeatingDetails d = line.heating();
        List<String> lines = new ArrayList<>();
        lines.add(text("heating.total", money(steps.totalCosts()), money(steps.heatingCosts()),
                money(steps.hotWaterCosts()), number(steps.hotWaterShare().multiply(BigDecimal.valueOf(100)), 1),
                text(steps.formula() ? "heating.formula" : "heating.meter")));
        if (steps.heatingCosts().signum() > 0) {
            if (steps.heatingByAreaOnly()) {
                lines.add(text("heating.heatingAreaOnly", number(steps.heatingAreaRate(), 4), number(d.area(), 2),
                        money(d.heatingArea())));
            } else {
                lines.add(text("heating.heating", number(steps.heatingConsumptionRate(), 4),
                        number(d.heatingUnits() == null ? BigDecimal.ZERO : d.heatingUnits(), 3),
                        money(d.heatingConsumption()), number(steps.heatingAreaRate(), 4), number(d.area(), 2),
                        money(d.heatingArea())));
            }
        }
        if (steps.hotWaterCosts().signum() > 0) {
            lines.add(text("heating.hotWater", number(steps.hotWaterConsumptionRate(), 4),
                    number(d.hotWaterM3() == null ? BigDecimal.ZERO : d.hotWaterM3(), 3),
                    money(d.hotWaterConsumption()), number(steps.hotWaterAreaRate(), 4), number(d.area(), 2),
                    money(d.hotWaterArea())));
        }
        if (d.co2TenantPercent() != null && steps.co2KgPerSqm() != null) {
            lines.add(text("heating.co2", number(steps.co2KgPerSqm(), 2), String.valueOf(d.co2TenantPercent()),
                    money(d.co2Costs()), money(d.co2LandlordShare())));
        }
        return lines;
    }

    private Map<String, String> texts() {
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("salutation", "intro", "billingPeriod", "usagePeriod", "units", "reference",
                "table.costType", "table.total", "table.key", "table.basis", "table.share", "totalCosts",
                "prepayments", "additional", "credit", "additionalRequest", "creditNote", "account", "laborCost",
                "laborCostNote", "direct", "prepayment", "inspection", "regards", "heading.heating",
                "layout.heading.payment", "layout.recipient", "layout.iban", "layout.referenceLabel",
                "layout.heading.prepayment", "layout.before", "layout.after", "layout.closing",
                "layout.heading.operating", "layout.operatingIntro", "layout.col.position", "layout.col.houseCosts",
                "layout.col.houseShares", "layout.col.yourShares", "layout.col.yourAmount", "layout.col.previous",
                "layout.operatingTotal", "layout.heading.keys", "layout.heading.yourData", "layout.rounding",
                "layout.heading.heating", "layout.heading.system", "layout.systemTotal", "layout.heatingOf",
                "layout.heading.co2", "layout.heatingTotal", "layout.heading.meters", "layout.col.meter",
                "layout.col.start", "layout.col.end", "layout.col.consumption", "layout.heading.tax", "layout.sum",
                "layout.heading.good", "layout.heading.questions")) {
            texts.put(key.replace(".", "_"), text(key));
        }
        return texts;
    }

    String emailSubject(String year) {
        return text("email.subject", year);
    }

    String emailText(String year) {
        return text("email.text", year);
    }

    private String text(String key, String... args) {
        return messages.getMessage("statement." + key, args, DocumentLanguage.locale());
    }

    private static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
    }

    private static String number(BigDecimal value, int decimals) {
        NumberFormat format = NumberFormat.getNumberInstance(DocumentLanguage.locale());
        format.setMinimumFractionDigits(decimals);
        format.setMaximumFractionDigits(decimals);
        return format.format(value);
    }

    /** A date in tables and short fields, in the language of the document (requirement 057). */
    private static String date(LocalDate date) {
        return DocumentLanguage.format().date(date);
    }
}
