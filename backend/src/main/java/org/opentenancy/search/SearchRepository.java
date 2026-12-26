package org.opentenancy.search;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.documents.DocumentFullText;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectConditionStep;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Read-only queries of the global search (requirement 141, ADR-046) over the tables of several modules, like the
 * reports: "contains" without case and accents ({@code ot_unaccent}, trigram indexes of changeset 0118), hits that
 * start with the text first. The organization is bound by row-level security. Labels name records the way their
 * pages do; nothing here is logged.
 */
@Repository
class SearchRepository {

    /** One hit: kind, record, two lines of text, and the record that owns it (documents). */
    record Hit(SearchKind kind, long id, String label, String detail, boolean archived, String type, String status,
            SearchKind ownerKind, Long ownerId, String passage) {

        Hit(SearchKind kind, long id, String label, String detail, boolean archived, String type, String status,
                SearchKind ownerKind, Long ownerId) {
            this(kind, id, label, detail, archived, type, status, ownerKind, ownerId, null);
        }

        Hit withPassage(String text) {
            return new Hit(kind, id, label, detail, archived, type, status, ownerKind, ownerId, text);
        }

        @Override
        public String toString() {
            return "Hit[kind=" + kind + ", id=" + id + ", redacted]";
        }
    }

    /** The hits of one kind (at most the limit) and how many there are in all. */
    record Group(SearchKind kind, int total, List<Hit> hits) {
    }

    private static final Field<String> SPACE = DSL.inline(" ");

    private final DSLContext dsl;

    SearchRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Group properties(String text, int limit) {
        Field<String> haystack = unaccent(DSL.concat(PROPERTY.NAME, SPACE, PROPERTY.STREET, SPACE, PROPERTY.ZIP_CODE,
                SPACE, PROPERTY.CITY));
        Condition match = haystack.like(contains(text));
        return group(SearchKind.PROPERTY, dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.STREET,
                        PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY, PROPERTY.ARCHIVED_AT)
                .from(PROPERTY).where(match), match, PROPERTY,
                order(unaccent(PROPERTY.NAME), text, PROPERTY.ARCHIVED_AT.isNotNull(), PROPERTY.NAME), limit,
                r -> new Hit(SearchKind.PROPERTY, r.get(PROPERTY.ID), r.get(PROPERTY.NAME),
                        r.get(PROPERTY.STREET) + " " + r.get(PROPERTY.HOUSE_NUMBER) + ", " + r.get(PROPERTY.ZIP_CODE)
                                + " " + r.get(PROPERTY.CITY),
                        r.get(PROPERTY.ARCHIVED_AT) != null, null, null, null, null));
    }

    Group units(String text, int limit) {
        Condition match = unaccent(UNIT.NAME).like(contains(text))
                .or(unaccent(PROPERTY.NAME).like(contains(text)));
        var from = UNIT.join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID));
        return group(SearchKind.UNIT, dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, PROPERTY.NAME, BUILDING.NAME,
                        PROPERTY.ARCHIVED_AT).from(from).where(match), match, from,
                order(unaccent(UNIT.NAME), text, PROPERTY.ARCHIVED_AT.isNotNull(), UNIT.NAME), limit,
                r -> new Hit(SearchKind.UNIT, r.get(UNIT.ID), r.get(UNIT.NAME) + " · " + r.get(PROPERTY.NAME),
                        r.get(BUILDING.NAME), r.get(PROPERTY.ARCHIVED_AT) != null, r.get(UNIT.TYPE), null, null,
                        null));
    }

    /** Contacts by name and company; with personal data also by email and phone numbers (decision 376). */
    Group contacts(String text, int limit, boolean personalData) {
        Condition match = unaccent(DSL.concat(DSL.coalesce(CONTACT.DISPLAY_NAME, ""), SPACE,
                DSL.coalesce(CONTACT.COMPANY_NAME, ""))).like(contains(text));
        if (personalData) {
            String digits = text.replaceAll("[^0-9+]", "");
            match = match.or(DSL.lower(CONTACT.EMAIL).like(contains(text)));
            if (digits.length() >= 4) {
                match = match.or(DSL.replace(DSL.coalesce(CONTACT.PHONE_MOBILE, ""), " ", "").like("%" + digits + "%"))
                        .or(DSL.replace(DSL.coalesce(CONTACT.PHONE_LANDLINE, ""), " ", "").like("%" + digits + "%"));
            }
            String iban = text.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
            if (iban.length() >= 4) {
                match = match.or(DSL.exists(DSL.selectOne().from(BANK_ACCOUNT).where(
                        BANK_ACCOUNT.CONTACT_ID.eq(CONTACT.ID),
                        BANK_ACCOUNT.IBAN.like("%" + iban + "%"))));
            }
        }
        Condition where = match;
        Field<String> trades = DSL.field("array_to_string({0}, ', ')", String.class, CONTACT.TRADES);
        return group(SearchKind.CONTACT, dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME, CONTACT.KIND, trades,
                        CONTACT.SERVICE_PROVIDER).from(CONTACT).where(where), where, CONTACT,
                order(unaccent(DSL.coalesce(CONTACT.DISPLAY_NAME, "")), text, DSL.falseCondition(),
                        CONTACT.DISPLAY_NAME), limit,
                r -> new Hit(SearchKind.CONTACT, r.get(CONTACT.ID), r.get(CONTACT.DISPLAY_NAME),
                        emptyToNull(r.get(trades)), false, r.get(CONTACT.KIND), null, null, null));
    }

    /** Leases by reference, tenant name or property. */
    Group leases(String text, int limit) {
        Field<String> tenants = DSL.field(DSL.select(DSL.groupConcat(CONTACT.DISPLAY_NAME).separator("; "))
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(LEASE.ID), LEASE_PARTY.ROLE.eq("TENANT")));
        Condition byTenant = DSL.exists(DSL.selectOne().from(LEASE_PARTY).join(CONTACT)
                .on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID)).where(LEASE_PARTY.LEASE_ID.eq(LEASE.ID),
                        unaccent(DSL.coalesce(CONTACT.DISPLAY_NAME, "")).like(contains(text))));
        Condition match = unaccent(DSL.coalesce(LEASE.REFERENCE, "")).like(contains(text)).or(byTenant)
                .or(unaccent(PROPERTY.NAME).like(contains(text)));
        var from = LEASE.join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID));
        return group(SearchKind.LEASE, dsl.select(LEASE.ID, LEASE.REFERENCE, PROPERTY.NAME, PROPERTY.ARCHIVED_AT,
                        LEASE.END_DATE, tenants.as("tenants")).from(from).where(match), match, from,
                order(unaccent(DSL.coalesce(LEASE.REFERENCE, "")), text, LEASE.END_DATE.lt(BusinessDays.TODAY),
                        LEASE.REFERENCE), limit,
                r -> new Hit(SearchKind.LEASE, r.get(LEASE.ID), join(r.get(LEASE.REFERENCE), r.get("tenants",
                        String.class)), r.get(PROPERTY.NAME), r.get(PROPERTY.ARCHIVED_AT) != null, null, null, null,
                        null));
    }

    /** Tickets by number ("T-000002" or "2") or title. */
    Group tickets(String text, int limit) {
        Condition match = unaccent(TICKET.TITLE).like(contains(text));
        String digits = text.replaceAll("\\D", "");
        if (!digits.isEmpty() && digits.length() <= 9) {
            match = match.or(TICKET.NUMBER.eq(Integer.parseInt(digits)));
        }
        var from = TICKET.join(PROPERTY).on(PROPERTY.ID.eq(TICKET.PROPERTY_ID));
        Condition where = match;
        return group(SearchKind.TICKET, dsl.select(TICKET.ID, TICKET.NUMBER, TICKET.TITLE, TICKET.STATUS,
                        PROPERTY.NAME).from(from).where(where), where, from,
                order(unaccent(TICKET.TITLE), text, TICKET.STATUS.in("DONE", "CANCELLED"), TICKET.NUMBER),
                limit,
                r -> new Hit(SearchKind.TICKET, r.get(TICKET.ID), "T-%06d · %s".formatted(r.get(TICKET.NUMBER),
                        r.get(TICKET.TITLE)), r.get(PROPERTY.NAME), false, null, r.get(TICKET.STATUS), null, null));
    }

    /** Requests from the portal by the requester's name or the property. */
    Group requests(String text, int limit) {
        Condition match = unaccent(DSL.coalesce(CONTACT.DISPLAY_NAME, "")).like(contains(text))
                .or(unaccent(DSL.coalesce(PROPERTY.NAME, "")).like(contains(text)));
        var from = PORTAL_REQUEST.leftJoin(CONTACT).on(CONTACT.ID.eq(PORTAL_REQUEST.CONTACT_ID))
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(PORTAL_REQUEST.PROPERTY_ID));
        return group(SearchKind.REQUEST, dsl.select(PORTAL_REQUEST.ID, PORTAL_REQUEST.TYPE, PORTAL_REQUEST.STATUS,
                        CONTACT.DISPLAY_NAME, PROPERTY.NAME).from(from).where(match), match, from,
                new SortField<?>[] {PORTAL_REQUEST.SUBMITTED_AT.desc(), PORTAL_REQUEST.ID.desc()}, limit,
                r -> new Hit(SearchKind.REQUEST, r.get(PORTAL_REQUEST.ID), r.get(CONTACT.DISPLAY_NAME),
                        r.get(PROPERTY.NAME), false, r.get(PORTAL_REQUEST.TYPE), r.get(PORTAL_REQUEST.STATUS), null,
                        null));
    }

    /**
     * Documents by file name and description, and by their text (requirement 167, decision 443), with the record they
     * belong to. Hits by name come first, then hits by text with the best match first; a hit by text carries the
     * passage. Contact documents only with personal data (decision 71).
     */
    Group documents(String text, int limit, boolean personalData) {
        Condition byName = unaccent(DSL.concat(DOCUMENT.FILE_NAME, SPACE, DSL.coalesce(DOCUMENT.DESCRIPTION, "")))
                .like(contains(text));
        Condition match = byName.or(DocumentFullText.matches(DOCUMENT.ID, text));
        if (!personalData) {
            match = match.and(DOCUMENT.CONTACT_ID.isNull()).and(DOCUMENT.PERSONAL.isFalse());
        }
        Field<Boolean> named = DSL.field(byName);
        Group group = group(SearchKind.DOCUMENT, dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.DESCRIPTION,
                        DOCUMENT.CATEGORY, DOCUMENT.LEASE_ID, DOCUMENT.TICKET_ID, DOCUMENT.PROPERTY_ID,
                        DOCUMENT.UNIT_ID, DOCUMENT.CONTACT_ID, named.as("named")).from(DOCUMENT).where(match), match,
                DOCUMENT, new SortField<?>[] {
                    DSL.when(byName, 0).otherwise(1).asc(),
                    DocumentFullText.rank(DOCUMENT.ID, text).desc(),
                    DOCUMENT.CREATED_AT.desc(), DOCUMENT.ID.desc()},
                limit, r -> Boolean.TRUE.equals(r.get("named", Boolean.class)) ? document(r)
                        : document(r).withPassage(""));
        List<Long> byText = group.hits().stream().filter(h -> h.passage() != null).map(Hit::id).toList();
        Map<Long, String> passages = DocumentFullText.passages(dsl, byText, text);
        return new Group(group.kind(), group.total(), group.hits().stream()
                .map(h -> h.passage() == null ? h : h.withPassage(passages.get(h.id())))
                .toList());
    }

    private static Hit document(Record r) {
        SearchKind ownerKind;
        Long ownerId;
        if (r.get(DOCUMENT.LEASE_ID) != null) {
            ownerKind = SearchKind.LEASE;
            ownerId = r.get(DOCUMENT.LEASE_ID);
        } else if (r.get(DOCUMENT.TICKET_ID) != null) {
            ownerKind = SearchKind.TICKET;
            ownerId = r.get(DOCUMENT.TICKET_ID);
        } else if (r.get(DOCUMENT.UNIT_ID) != null) {
            ownerKind = SearchKind.UNIT;
            ownerId = r.get(DOCUMENT.UNIT_ID);
        } else if (r.get(DOCUMENT.PROPERTY_ID) != null) {
            ownerKind = SearchKind.PROPERTY;
            ownerId = r.get(DOCUMENT.PROPERTY_ID);
        } else {
            ownerKind = SearchKind.CONTACT;
            ownerId = r.get(DOCUMENT.CONTACT_ID);
        }
        String description = r.get(DOCUMENT.DESCRIPTION);
        return new Hit(SearchKind.DOCUMENT, r.get(DOCUMENT.ID),
                description == null || description.isBlank() ? r.get(DOCUMENT.FILE_NAME) : description,
                r.get(DOCUMENT.FILE_NAME), false, r.get(DOCUMENT.CATEGORY), null, ownerKind, ownerId);
    }

    private <R extends Record> Group group(SearchKind kind, SelectConditionStep<R> select, Condition match,
            org.jooq.TableLike<?> from, SortField<?>[] order, int limit, java.util.function.Function<R, Hit> map) {
        List<Hit> hits = select.orderBy(order).limit(limit).fetch(map::apply);
        int total = hits.size() < limit ? hits.size() : dsl.fetchCount(DSL.selectOne().from(from).where(match));
        return new Group(kind, total, hits);
    }

    /** Hits whose text starts with the search text first, then the rest; finished or archived ones last. */
    private static SortField<?>[] order(Field<String> text, String query, Condition later, Field<?> then) {
        return new SortField<?>[] {
            DSL.when(later, 1).otherwise(0).asc(),
            DSL.when(text.like(DSL.function("ot_unaccent", String.class, DSL.val(escape(query))).concat("%")), 0)
                    .otherwise(1).asc(),
            then.asc()};
    }

    private static Field<String> unaccent(Field<String> field) {
        return DSL.function("ot_unaccent", String.class, field);
    }

    /** "contains" pattern of the normalized search text (case and accents removed by the database). */
    private static Field<String> contains(String text) {
        return DSL.val("%").concat(DSL.function("ot_unaccent", String.class, DSL.val(escape(text)))).concat("%");
    }

    private static String escape(String text) {
        return text.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String join(String reference, String tenants) {
        if (reference == null) {
            return tenants == null ? "" : tenants;
        }
        return tenants == null ? reference : reference + " · " + tenants;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
