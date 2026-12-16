package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.tenancy.LeaseContractRepository.Party;
import org.opentenancy.tenancy.LeaseContractRepository.UnitFacts;
import org.opentenancy.tenancy.LeaseContractService.ContractInput;
import org.opentenancy.tenancy.LeaseContractService.Draft;
import org.opentenancy.tenancy.LeaseContractService.Facts;

/**
 * The variables of the lease contract templates (requirement 065): computed here, the template only shows them
 * (requirement 056). Amounts and dates in the format of the document language.
 */
final class LeaseContractData {

    private static final Set<String> AREA_TYPES = Set.of("APARTMENT", "COMMERCIAL");

    /** Texts of the templates from the language files ({@code contract.text.*}, requirement 056). */
    static final List<String> TEXTS = List.of(
            "between",
            "landlord",
            "tenant",
            "and",
            "contactPerson",
            "p1",
            "p1Intro",
            "p1Following",
            "unitName",
            "unitType",
            "unitFloor",
            "unitArea",
            "unitRooms",
            "p1Area",
            "p1AreaNote",
            "p1Shared",
            "p2",
            "p2Start",
            "p2Indefinite",
            "p2FixedTerm",
            "p2FixedTermReason",
            "p2FixedTermInfo",
            "p2Waiver",
            "p2Continuation",
            "p3",
            "p3Intro",
            "p3Total",
            "p3PerSqm",
            "p3Due",
            "p3DueFramework",
            "p4",
            "p4Intro",
            "p4IntroFramework",
            "costType",
            "costKey",
            "p4Heating",
            "p4HeatingFramework",
            "p4ByConsumption",
            "p4ByArea",
            "p4Prepayment",
            "p4PrepaymentFramework",
            "p5",
            "p5Statutory",
            "p5Index",
            "p5IndexPoints",
            "p5IndexPointsAfter",
            "p5IndexChange",
            "p5Stepped",
            "p5From",
            "p5SteppedNote",
            "p6",
            "p6Amount",
            "p6Instalments",
            "p6Investment",
            "p7",
            "p7State",
            "p7Equipment",
            "p7Keys",
            "p7Protocol",
            "p8",
            "p8Tenant",
            "p8Landlord",
            "p9",
            "p9Text",
            "p9PerRepair",
            "p9PerYear",
            "p9OfRent",
            "p9Note",
            "p10",
            "p10Text",
            "p11",
            "p11Text",
            "p12",
            "p12Garden",
            "p12HouseRules",
            "p12Satellite",
            "p13",
            "p13Text",
            "attachments",
            "signatures",
            "placeDate",
            "signLandlord",
            "signTenant",
            "signGuarantor",
            "guarantorsNote",
            "fwTerm",
            "fwEnd",
            "fwIndefinite",
            "fwTermination",
            "fwFurther");

    private LeaseContractData() {
    }

    /** Texts of the language files with arguments: {@code (key, args) -> text}. */
    interface Texts extends BiFunction<String, Object[], String> {

        default String get(String key, Object... args) {
            return apply(key, args);
        }
    }

    static Map<String, Object> of(Draft draft, Set<LeaseContractClause> clauses, ContractInput input, Facts facts,
            boolean translation, Texts texts) {
        LetterFormat format = DocumentLanguage.format();
        LeaseDetails details = draft.lease();
        LeaseData lease = details.lease().data();
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("title", texts.get("contract.title"));
        v.put("translationNotice", translation ? texts.get("contract.translationNotice") : null);
        v.put("frameworkNotice", draft.jurisdiction() == Jurisdiction.DE ? null
                : texts.get("contract.frameworkNotice",
                        texts.get("contract.jurisdiction." + draft.jurisdiction().name())));
        v.put("landlords", parties(draft.landlords()));
        v.put("management", texts.get("contract.representedBy", facts.management()));
        v.put("contactPerson", facts.contactPerson());
        v.put("tenants", parties(draft.tenants()));
        v.put("guarantors", draft.jurisdiction() == Jurisdiction.DE
                ? facts.guarantors().stream().map(Party::name).toList() : List.of());

        // § 1 Object
        v.put("address", facts.address());
        List<Map<String, Object>> units = new ArrayList<>();
        BigDecimal area = BigDecimal.ZERO;
        BigDecimal rooms = BigDecimal.ZERO;
        for (UnitFacts u : draft.units()) {
            Map<String, Object> unit = new LinkedHashMap<>();
            unit.put("name", u.name());
            unit.put("type", texts.get("contract.unitType." + u.type()));
            unit.put("floor", u.floor());
            unit.put("area", u.area() == null ? null : format.decimal(u.area(), 2) + " m²");
            unit.put("rooms", u.rooms() == null ? null : format.decimal(u.rooms(), 1));
            units.add(unit);
            if (AREA_TYPES.contains(u.type()) && u.area() != null) {
                area = area.add(u.area());
            }
            if (u.rooms() != null) {
                rooms = rooms.add(u.rooms());
            }
        }
        v.put("units", units);
        v.put("area", format.decimal(area, 2) + " m²");
        v.put("rooms", rooms.signum() == 0 ? null : format.decimal(rooms, 1));

        // § 2 Term
        v.put("startDate", format.longDate(lease.startDate()));
        v.put("endDate", lease.endDate() == null ? null : format.longDate(lease.endDate()));
        v.put("fixedTermReason", clauses.contains(LeaseContractClause.FIXED_TERM)
                ? texts.get("contract.fixedTerm.reason." + input.fixedTermReason().name()) : null);

        // § 3 Rent: the initial term (decision 209); total and base rent per m² computed here.
        RentTerm initial = details.rentTerms().getFirst();
        List<Map<String, Object>> rentRows = new ArrayList<>();
        for (RentComponent component : initial.components()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", texts.get("contract.component." + component.type().name()));
            row.put("amount", format.money(component.amount()));
            rentRows.add(row);
        }
        BigDecimal baseRent = initial.amountOf(RentComponentType.BASE_RENT);
        v.put("rentRows", rentRows);
        v.put("total", format.money(initial.total()));
        BigDecimal perSqm = LeaseContractService.perSqm(baseRent, area);
        v.put("perSqm", perSqm == null ? null : format.money(perSqm));
        v.put("account", Map.of("name", facts.accountName(), "iban",
                facts.iban().replaceAll("(.{4})", "$1 ").strip()));

        // § 4 Operating costs
        v.put("costTypes", facts.costTypes().stream()
                .map(c -> Map.<String, Object>of("name", c.name(), "key", texts.get("statement.key." + c.key())))
                .toList());
        v.put("heating", facts.heatingPercent() == null ? null
                : Map.of("consumption", facts.heatingPercent() + " %", "area", (100 - facts.heatingPercent()) + " %"));

        // § 5 Rent changes
        v.put("indexBase", clauses.contains(LeaseContractClause.INDEX_RENT) ? Map.of(
                "month", lease.indexBaseMonth() == null ? "" : format.date(lease.indexBaseMonth()),
                "value", format.decimal(lease.indexBaseValue(), 1)) : null);
        v.put("steps", clauses.contains(LeaseContractClause.STEPPED_RENT) ? details.rentTerms().stream()
                .filter(t -> t.reason() == RentTermReason.STEP)
                .map(t -> Map.<String, Object>of("from", format.longDate(t.validFrom()),
                        "amount", format.money(t.amountOf(RentComponentType.BASE_RENT))))
                .toList() : List.of());

        // § 6 Deposit: three instalments in Germany (§ 551 (2) BGB).
        VersionedDepositView deposit = VersionedDepositView.of(details);
        v.put("deposit", deposit == null ? null : Map.of(
                "amount", format.money(deposit.amount()),
                "instalment", format.money(deposit.amount().divide(
                        BigDecimal.valueOf(LeaseContractService.DEPOSIT_INSTALMENTS), 2, RoundingMode.HALF_UP)),
                "type", texts.get("contract.depositType." + deposit.type())));

        // § 7 Condition and keys
        LeaseContractService.Condition condition = input.condition();
        v.put("condition", condition == null || condition.state() == null ? null : Map.of(
                "state", texts.get("contract.condition.state." + condition.state().name()),
                "text", condition.text() == null ? "" : condition.text()));
        v.put("equipment", condition == null ? List.of() : condition.equipment());
        v.put("keys", condition == null ? List.of() : condition.keys().stream()
                .map(k -> Map.<String, Object>of("kind", k.kind(), "count", String.valueOf(k.count()))).toList());

        // Clauses that depend on a choice (decision 211).
        Map<String, Object> chosen = new LinkedHashMap<>();
        for (LeaseContractClause clause : LeaseContractClause.values()) {
            chosen.put(clause.name(), clauses.contains(clause));
        }
        v.put("clauses", chosen);
        // The template language allows plain conditions only (ADR-027): the combined ones are computed here.
        v.put("statutoryIncrease", !clauses.contains(LeaseContractClause.INDEX_RENT)
                && !clauses.contains(LeaseContractClause.STEPPED_RENT));
        v.put("furtherAgreements", clauses.contains(LeaseContractClause.GARDEN)
                || clauses.contains(LeaseContractClause.HOUSE_RULES) || clauses.contains(LeaseContractClause.SATELLITE));
        v.put("hasEquipment", condition != null && !condition.equipment().isEmpty());
        v.put("hasKeys", condition != null && !condition.keys().isEmpty());
        v.put("hasGuarantors", !((List<?>) v.get("guarantors")).isEmpty());
        BigDecimal perRepair = input.smallRepairLimit() == null ? LeaseContractService.SMALL_REPAIR_DEFAULT
                : input.smallRepairLimit();
        BigDecimal perYear = baseRent.multiply(BigDecimal.valueOf(12L * LeaseContractService.SMALL_REPAIR_YEAR_PERCENT))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        v.put("smallRepairs", Map.of("perRepair", format.money(perRepair), "perYear", format.money(perYear),
                "percent", LeaseContractService.SMALL_REPAIR_YEAR_PERCENT + " %"));
        v.put("attachments", draft.attachments().stream().filter(a -> input.attachmentIds().contains(a.documentId()))
                .map(a -> texts.get("contract.attachment." + a.category()) + ": " + a.fileName()).toList());
        Map<String, String> text = new LinkedHashMap<>();
        TEXTS.forEach(key -> text.put(key, texts.get("contract.text." + key)));
        v.put("text", text);
        v.put("hasAttachments", !((List<?>) v.get("attachments")).isEmpty());
        v.put("place", facts.place());
        v.put("date", format.longDate(facts.today()));
        return v;
    }

    private static List<Map<String, Object>> parties(List<Party> parties) {
        return parties.stream().map(p -> {
            Map<String, Object> party = new LinkedHashMap<>();
            party.put("name", p.name());
            party.put("address", p.address() == null ? "" : p.address());
            return party;
        }).toList();
    }

    /** The deposit of the lease, if agreed. */
    private record VersionedDepositView(BigDecimal amount, String type) {

        static VersionedDepositView of(LeaseDetails details) {
            if (details.deposit() == null || details.deposit().deposit().amount() == null) {
                return null;
            }
            return new VersionedDepositView(details.deposit().deposit().amount(),
                    details.deposit().deposit().type().name());
        }
    }
}
