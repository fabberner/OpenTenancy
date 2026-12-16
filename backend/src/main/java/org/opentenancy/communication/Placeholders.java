package org.opentenancy.communication;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The whitelist of placeholders per template category (ADR-015); the UI explains each key. */
final class Placeholders {

    static final List<String> COMMON = List.of("organization.name", "date.today", "recipient.name",
            "recipient.salutation", "recipient.address");
    static final List<String> LEASE = List.of("lease.reference", "lease.startDate", "lease.endDate",
            "lease.moveInDate", "lease.baseRent", "tenant.names", "property.name", "property.address", "unit.names");
    static final List<String> CONTACT = List.of("contact.name", "contact.salutation", "contact.address");
    static final List<String> TICKET = List.of("ticket.reference", "ticket.title", "ticket.description",
            "ticket.place", "ticket.costLimit", "ticket.reportedAt", "property.name", "property.address");
    static final List<String> INCREASE = List.of("increase.currentRent", "increase.newRent",
            "increase.difference", "increase.effectiveDate", "increase.consentDeadline", "increase.justification",
            "increase.indexOldMonth", "increase.indexOldValue", "increase.indexNewMonth", "increase.indexNewValue",
            "increase.indexChange");

    /** Permission letters (requirement 061): persons, period, scope, conditions and the reason of a refusal. */
    static final List<String> PERMISSION = List.of("permission.persons", "permission.period", "permission.scope",
            "permission.conditions", "permission.reason");

    /** Sales (requirement 063): dates, buyers, sellers and the units sold. */
    static final List<String> SALE = List.of("sale.transferDate", "sale.landRegisterDate", "sale.buyers",
            "sale.sellers", "sale.units");

    /** Deposit settlement (requirement 072): amounts, deductions as lines, the payout account and the legal note. */
    static final List<String> DEPOSIT = List.of("deposit.balance", "deposit.deductions", "deposit.retention",
            "deposit.retentionReason", "deposit.retentionNote", "deposit.payout", "deposit.iban", "deposit.legal",
            "deposit.backPayment");

    /** Circulars (requirement 178): the same text for everybody, so no recipient placeholders. */
    static final List<String> CIRCULAR = List.of("organization.name", "date.today", "property.name",
            "property.address", "circular.date", "circular.from", "circular.to", "circular.place");

    /** An access code for the tenant portal, created when the letter is written (requirement 027). */
    static final String PORTAL_ACCESS_CODE = "portal.accessCode";
    /** Where the code is entered: the registration page of the portal (requirement 150). */
    static final String PORTAL_URL = "portal.url";
    static final List<String> PORTAL = List.of(PORTAL_ACCESS_CODE, PORTAL_URL);

    private static final Map<TemplateCategory, List<String>> BY_CATEGORY = Map.of(
            TemplateCategory.TENANT, join(COMMON, LEASE, PORTAL),
            TemplateCategory.CONTACT, join(COMMON, CONTACT, PORTAL),
            TemplateCategory.CONTRACTOR, join(COMMON, CONTACT, TICKET),
            TemplateCategory.RENT_INCREASE, join(COMMON, LEASE, INCREASE, PORTAL),
            TemplateCategory.GENERAL, COMMON,
            TemplateCategory.PERMISSION, join(COMMON, LEASE, PERMISSION),
            TemplateCategory.SALE, join(COMMON, LEASE, SALE),
            TemplateCategory.DEPOSIT, join(COMMON, LEASE, DEPOSIT),
            TemplateCategory.CIRCULAR, CIRCULAR,
            TemplateCategory.SALE_CONSENT, join(COMMON, CONTACT, SALE, List.of("property.name", "property.address")));

    private Placeholders() {
    }

    static List<String> of(TemplateCategory category) {
        return BY_CATEGORY.get(category);
    }

    @SafeVarargs
    private static List<String> join(List<String>... lists) {
        List<String> all = new ArrayList<>();
        for (List<String> list : lists) {
            list.stream().filter(key -> !all.contains(key)).forEach(all::add);
        }
        return Collections.unmodifiableList(all);
    }
}
