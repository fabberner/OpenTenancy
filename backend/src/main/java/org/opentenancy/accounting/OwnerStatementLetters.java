package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opentenancy.accounting.OwnerReportRepository.Addresses;
import org.opentenancy.accounting.OwnerReportRepository.Report;
import org.opentenancy.accounting.OwnerStatementRepository.LineView;
import org.opentenancy.accounting.OwnerStatementRepository.ShareView;
import org.opentenancy.accounting.OwnerStatementRepository.Statement;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The owner statement letter (requirement 023): summary with the carried-forward balance, the lines by kind, and the
 * owner report as appendix (decision 79). Written in the language of the organization (German for now).
 */
@Component
class OwnerStatementLetters {


    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;

    OwnerStatementLetters(DocumentTemplates templates, LetterFrames frames, MessageSource messages) {
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
    }

    record Letter(Statement statement, ShareView share, List<LineView> lines, Addresses addresses, Report report,
            LocalDate date) {
    }

    byte[] render(Letter letter) {
        ShareView s = letter.share();
        Map<String, Object> v = new LinkedHashMap<>();
        Addresses a = letter.addresses();
        v.put("organization", a.organization());
        v.put("ownerName", a.ownerName());
        v.put("ownerAddress", a.ownerAddress());
        v.put("propertyName", a.propertyName());
        v.put("propertyAddress", a.propertyAddress());
        v.put("date", date(letter.date()));
        v.put("title", text("title"));
        v.put("period", date(letter.statement().periodFrom()) + " – "
                + date(letter.statement().periodTo()));
        Map<String, String> summary = new HashMap<>();
        summary.put("opening", money(s.openingBalance()));
        summary.put("income", money(s.income()));
        summary.put("expenses", "- " + money(s.expenses()));
        summary.put("fee", "- " + money(s.managementFee()));
        summary.put("feeVat", "- " + money(s.managementFeeVat()));
        summary.put("corrections", s.corrections().signum() == 0 ? null : money(s.corrections()));
        summary.put("payouts", "- " + money(s.payouts()));
        summary.put("closing", money(s.closingBalance().abs()));
        v.put("summary", summary);
        v.put("closingText", text(s.closingBalance().signum() < 0 ? "closing.owed" : "closing.credit"));

        List<Map<String, String>> income = new ArrayList<>();
        List<Map<String, String>> expenses = new ArrayList<>();
        List<Map<String, String>> fees = new ArrayList<>();
        List<Map<String, String>> corrections = new ArrayList<>();
        List<Map<String, String>> payouts = new ArrayList<>();
        for (LineView line : letter.lines()) {
            Map<String, String> row = new HashMap<>();
            row.put("total", money(line.total()));
            row.put("share", money(line.share()));
            row.put("fraction", line.shareNumerator() + "/" + line.shareDenominator());
            row.put("date", line.itemDate() == null ? "" : date(line.itemDate()));
            switch (line.kind()) {
                case INCOME -> {
                    row.put("lease", line.leaseReference());
                    row.put("category", text("category." + line.category()));
                    income.add(row);
                }
                case HOUSE_MONEY -> {
                    row.put("costType", text("houseMoney"));
                    row.put("vendor", "");
                    expenses.add(row);
                }
                case EXPENSE -> {
                    row.put("costType", line.costTypeName());
                    row.put("vendor", line.vendorName() == null ? "" : line.vendorName()
                            + (line.invoiceNumber() == null ? "" : " (" + line.invoiceNumber() + ")"));
                    expenses.add(row);
                }
                case FEE -> {
                    row.put("label", text("unitType." + line.category()));
                    row.put("count", String.valueOf(line.unitCount()));
                    fees.add(row);
                }
                case FEE_VAT -> {
                    row.put("label", text("vatOn", text("unitType." + line.category())));
                    row.put("count", "");
                    fees.add(row);
                }
                case CORRECTION -> {
                    row.put("label", text("correction." + line.category()));
                    corrections.add(row);
                }
                case PAYOUT -> {
                    row.put("payee", line.counterpartyName() == null ? "" : line.counterpartyName());
                    payouts.add(row);
                }
            }
        }
        v.put("income", income);
        v.put("expenses", expenses);
        v.put("fees", fees);
        v.put("corrections", corrections);
        v.put("payouts", payouts);

        Report report = letter.report();
        List<Map<String, String>> rentRoll = new ArrayList<>();
        report.rentRoll().forEach(row -> {
            Map<String, String> r = new HashMap<>();
            r.put("units", row.units());
            r.put("area", row.areaSqm() == null || row.areaSqm().signum() == 0 ? ""
                    : number(row.areaSqm()) + " m²");
            r.put("lease", row.vacant() ? text("vacant") : row.leaseReference());
            r.put("tenants", row.vacant() ? "" : row.tenants());
            r.put("baseRent", row.vacant() ? "" : money(row.baseRent()));
            r.put("prepayments", row.vacant() ? "" : money(row.prepayments()));
            r.put("overdue", row.vacant() || row.overdue().signum() == 0 ? "" : money(row.overdue()));
            rentRoll.add(r);
        });
        v.put("rentRoll", rentRoll);
        String vacant = report.rentRoll().stream().filter(OwnerReportRepository.RentRollRow::vacant)
                .map(OwnerReportRepository.RentRollRow::units).collect(Collectors.joining(", "));
        v.put("vacancyText", text("vacancy") + ": " + (vacant.isEmpty() ? text("none") : vacant));
        v.put("co2Text", report.co2LandlordShare().signum() == 0 ? null
                : text("co2LandlordShare", money(report.co2LandlordShare())));
        v.put("tickets", report.tickets().stream().map(t -> Map.of("date", date(t.reportedOn()),
                "title", t.title(), "status", text("ticketStatus." + t.status()))).toList());
        v.put("leaseEnds", report.leaseEnds().stream().map(e -> Map.of("lease", e.leaseReference(),
                "units", e.units(), "date", date(e.endDate()))).toList());
        v.put("text", texts());
        List<String> recipient = new ArrayList<>();
        recipient.add(a.ownerName());
        recipient.addAll(a.ownerAddress());
        return templates.render(DocumentType.OWNER_STATEMENT, v, DocumentLanguage.locale(), frames.letter(recipient,
                List.of(InfoRow.date(date(letter.date()), DocumentLanguage.locale())), DocumentLanguage.locale()));
    }

    String fileName(Statement statement, ShareView share) {
        return "Eigentuemerabrechnung-" + statement.periodFrom() + "-" + statement.periodTo() + "-" + share.ownerId()
                + ".pdf";
    }

    String emailSubject(Statement statement) {
        return text("email.subject", date(statement.periodFrom()), date(statement.periodTo()));
    }

    String emailText(Statement statement) {
        return text("email.text", statement.propertyName());
    }

    String description(Statement statement) {
        return text("title") + " " + date(statement.periodFrom()) + " – " + date(statement.periodTo());
    }

    private Map<String, String> texts() {
        Map<String, String> texts = new HashMap<>();
        for (String key : List.of("period", "intro", "opening", "income", "expenses", "fee", "feeVat",
                "corrections", "payouts", "lease", "category", "total", "share", "yourShare", "paidOn", "costType",
                "vendor", "unitType", "unitMonths", "date", "correctionOf", "payee", "amount", "regards",
                "reportTitle", "asOf", "rentRoll", "units", "area", "tenants", "baseRent", "prepayments", "overdue",
                "tickets", "none", "reportedOn", "ticket", "status", "leaseEnds", "endDate")) {
            texts.put(key, text(key));
        }
        return texts;
    }

    private String text(String key, String... args) {
        return messages.getMessage("owner." + key, args, DocumentLanguage.locale());
    }

    private static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
    }

    private static String number(BigDecimal value) {
        NumberFormat format = NumberFormat.getNumberInstance(DocumentLanguage.locale());
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return format.format(value);
    }

    /** A date in tables and short fields, in the language of the document (requirement 057). */
    private static String date(LocalDate date) {
        return DocumentLanguage.format().date(date);
    }
}
