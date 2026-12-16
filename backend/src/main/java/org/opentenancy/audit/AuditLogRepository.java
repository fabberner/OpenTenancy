package org.opentenancy.audit;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the audit log of the bound organization (row-level security). Records are named where a short name exists
 * (lease reference, property, unit and building name, cost type, bank account, invoice number, user); contacts are
 * shown by number only (decision 85).
 */
@Repository
class AuditLogRepository {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Berlin");
    private static final int HISTORY_LIMIT = 500;

    private final DSLContext dsl;
    private final ObjectMapper json;

    AuditLogRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    /**
     * One changed field: old and new value as JSON values (masked values are objects). For a reference to another
     * record ({@link #REFERENCES}) the labels name it where a short name exists (requirement 124); contacts stay numbers
     * (decision 85).
     */
    record FieldChange(String field, Object oldValue, Object newValue, String oldLabel, String newLabel) {

        FieldChange(String field, Object oldValue, Object newValue) {
            this(field, oldValue, newValue, null, null);
        }
    }

    /** Columns that refer to another record, and its table (requirement 124). */
    static final Map<String, String> REFERENCES = Map.ofEntries(
            Map.entry("property_id", "property"), Map.entry("unit_id", "unit"), Map.entry("building_id", "building"),
            Map.entry("lease_id", "lease"), Map.entry("cost_type_id", "cost_type"),
            Map.entry("managed_bank_account_id", "managed_bank_account"), Map.entry("bill_id", "bill"),
            Map.entry("responsible_user_id", "app_user"), Map.entry("assignee_id", "app_user"),
            Map.entry("cover_document_id", "document"), Map.entry("document_id", "document"),
            Map.entry("community_id", "community"));

    /** One entry by id, for the undo (requirement 124). */
    Optional<Entry> find(long id) {
        return entries(select().where(AUDIT_ENTRY.ID.eq(id)).fetch()).stream().findFirst();
    }

    /**
     * An entry; values of changes are personal data in places and never logged. {@code portalContactId}: the contact
     * of the portal account that acted (ADR-019), instead of a user.
     */
    record Entry(long id, Instant occurredAt, Long userId, String userName, Long portalContactId, String action,
            String table, Long recordId, String recordLabel, String parentTable, Long parentId,
            List<FieldChange> changes, Long undoes, Undone undone) {

        Entry withChanges(List<FieldChange> newChanges) {
            return new Entry(id, occurredAt, userId, userName, portalContactId, action, table, recordId, recordLabel,
                    parentTable, parentId, newChanges, undoes, undone);
        }

        Entry withUndone(Undone by) {
            return new Entry(id, occurredAt, userId, userName, portalContactId, action, table, recordId, recordLabel,
                    parentTable, parentId, changes, undoes, by);
        }

        @Override
        public String toString() {
            return "Entry[id=" + id + ", action=" + action + ", table=" + table + ", redacted]";
        }
    }

    /** The undo that took an entry back and still stands (requirement 132): its entry, time and user. */
    record Undone(long entryId, Instant at, String userName) {
    }

    record Filter(LocalDate from, LocalDate to, Long userId, String table, String action, Long recordId) {
    }

    PageResponse<Entry> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.from() != null) {
            conditions.add(AUDIT_ENTRY.OCCURRED_AT.ge(filter.from().atStartOfDay(BUSINESS_ZONE).toOffsetDateTime()));
        }
        if (filter.to() != null) {
            conditions.add(AUDIT_ENTRY.OCCURRED_AT.lt(filter.to().plusDays(1).atStartOfDay(BUSINESS_ZONE)
                    .toOffsetDateTime()));
        }
        if (filter.userId() != null) {
            conditions.add(AUDIT_ENTRY.USER_ID.eq(filter.userId()));
        }
        if (filter.table() != null) {
            conditions.add(AUDIT_ENTRY.TABLE_NAME.eq(filter.table()));
        }
        if (filter.action() != null) {
            conditions.add(AUDIT_ENTRY.ACTION.eq(filter.action()));
        }
        if (filter.recordId() != null) {
            conditions.add(AUDIT_ENTRY.RECORD_ID.eq(filter.recordId()));
        }
        Condition where = DSL.and(conditions);
        List<Entry> items = entries(select().where(where)
                .orderBy(AUDIT_ENTRY.OCCURRED_AT.desc(), AUDIT_ENTRY.ID.desc())
                .limit(query.size()).offset(query.offset()).fetch());
        return PageResponse.of(items, query, dsl.fetchCount(AUDIT_ENTRY, where));
    }

    /** The entries of a record and of its child records (e.g. rent terms of a lease), newest first. */
    List<Entry> history(String table, long recordId) {
        return entries(select()
                .where(AUDIT_ENTRY.TABLE_NAME.eq(table).and(AUDIT_ENTRY.RECORD_ID.eq(recordId))
                        .or(AUDIT_ENTRY.PARENT_TABLE.eq(table).and(AUDIT_ENTRY.PARENT_ID.eq(recordId))))
                .orderBy(AUDIT_ENTRY.OCCURRED_AT.desc(), AUDIT_ENTRY.ID.desc())
                .limit(HISTORY_LIMIT).fetch());
    }

    /** Who acted: a user (with name), a portal user (tenant or owner) or the system (jobs, migrations). */
    enum ActorKind {
        USER,
        PORTAL,
        SYSTEM
    }

    /** One end of the change information: when and by whom. */
    record Change(Instant at, ActorKind actorKind, String userName) {
    }

    /**
     * When a record was created and last changed, and by whom (requirement 046): the first INSERT of the record and
     * the latest entry of the record or its child records; empty ends for records older than the audit log.
     */
    record ChangeInfo(Change created, Change lastChanged) {
    }

    ChangeInfo changeInfo(String table, long recordId) {
        Record created = select()
                .where(AUDIT_ENTRY.TABLE_NAME.eq(table), AUDIT_ENTRY.RECORD_ID.eq(recordId),
                        AUDIT_ENTRY.ACTION.eq("INSERT"))
                .orderBy(AUDIT_ENTRY.OCCURRED_AT, AUDIT_ENTRY.ID).limit(1).fetchOne();
        Record latest = select()
                .where(AUDIT_ENTRY.TABLE_NAME.eq(table).and(AUDIT_ENTRY.RECORD_ID.eq(recordId))
                        .or(AUDIT_ENTRY.PARENT_TABLE.eq(table).and(AUDIT_ENTRY.PARENT_ID.eq(recordId))))
                .orderBy(AUDIT_ENTRY.OCCURRED_AT.desc(), AUDIT_ENTRY.ID.desc()).limit(1).fetchOne();
        return new ChangeInfo(change(created), change(latest));
    }

    private static Change change(Record r) {
        if (r == null) {
            return null;
        }
        ActorKind kind = r.get(AUDIT_ENTRY.USER_ID) != null ? ActorKind.USER
                : r.get(AUDIT_ENTRY.PORTAL_ACCOUNT_ID) != null ? ActorKind.PORTAL : ActorKind.SYSTEM;
        return new Change(r.get(AUDIT_ENTRY.OCCURRED_AT).toInstant(), kind,
                kind == ActorKind.USER ? r.get(APP_USER.DISPLAY_NAME) : null);
    }

    /** Tables that appear in the log, for the filter. */
    List<String> tables() {
        return dsl.selectDistinct(AUDIT_ENTRY.TABLE_NAME).from(AUDIT_ENTRY).orderBy(AUDIT_ENTRY.TABLE_NAME)
                .fetch(AUDIT_ENTRY.TABLE_NAME);
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(AUDIT_ENTRY.fields()).select(APP_USER.DISPLAY_NAME, PORTAL_ACCOUNT.CONTACT_ID).from(AUDIT_ENTRY)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(AUDIT_ENTRY.USER_ID))
                .leftJoin(PORTAL_ACCOUNT).on(PORTAL_ACCOUNT.ID.eq(AUDIT_ENTRY.PORTAL_ACCOUNT_ID));
    }

    private List<Entry> entries(List<Record> records) {
        Map<String, Set<Long>> ids = new HashMap<>();
        for (Record r : records) {
            if (r.get(AUDIT_ENTRY.RECORD_ID) != null) {
                ids.computeIfAbsent(r.get(AUDIT_ENTRY.TABLE_NAME), k -> new HashSet<>()).add(r.get(AUDIT_ENTRY.RECORD_ID));
            }
        }
        Map<String, Map<Long, String>> labels = new HashMap<>();
        ids.forEach((table, set) -> labels.put(table, labels(table, set)));
        List<Entry> entries = new ArrayList<>();
        for (Record r : records) {
            String table = r.get(AUDIT_ENTRY.TABLE_NAME);
            Long recordId = r.get(AUDIT_ENTRY.RECORD_ID);
            Map<String, List<Object>> changes = json.readValue(r.get(AUDIT_ENTRY.CHANGES).data(),
                    new TypeReference<LinkedHashMap<String, List<Object>>>() { });
            List<FieldChange> fields = new ArrayList<>();
            changes.forEach((field, values) -> fields.add(new FieldChange(field, values.get(0), values.get(1))));
            entries.add(new Entry(r.get(AUDIT_ENTRY.ID), r.get(AUDIT_ENTRY.OCCURRED_AT).toInstant(),
                    r.get(AUDIT_ENTRY.USER_ID), r.get(APP_USER.DISPLAY_NAME), r.get(PORTAL_ACCOUNT.CONTACT_ID),
                    r.get(AUDIT_ENTRY.ACTION), table,
                    recordId, recordId == null ? null : labels.getOrDefault(table, Map.of()).get(recordId),
                    r.get(AUDIT_ENTRY.PARENT_TABLE), r.get(AUDIT_ENTRY.PARENT_ID), fields,
                    r.get(AUDIT_ENTRY.UNDOES_ID), null));
        }
        return withUndone(withReferenceLabels(entries));
    }

    /**
     * Marks entries that were undone (requirement 132): an entry is undone when an UNDO entry names it and that undo
     * was not itself undone later (undoing an undo applies the change again).
     */
    private List<Entry> withUndone(List<Entry> entries) {
        if (entries.isEmpty()) {
            return entries;
        }
        Map<Long, List<Record>> undosOf = new HashMap<>();
        Set<Long> open = new HashSet<>(entries.stream().map(Entry::id).toList());
        Set<Long> seen = new HashSet<>();
        while (!open.isEmpty()) {
            seen.addAll(open);
            Set<Long> next = new HashSet<>();
            for (Record r : select().where(AUDIT_ENTRY.UNDOES_ID.in(open))
                    .orderBy(AUDIT_ENTRY.OCCURRED_AT, AUDIT_ENTRY.ID).fetch()) {
                undosOf.computeIfAbsent(r.get(AUDIT_ENTRY.UNDOES_ID), k -> new ArrayList<>()).add(r);
                if (!seen.contains(r.get(AUDIT_ENTRY.ID))) {
                    next.add(r.get(AUDIT_ENTRY.ID));
                }
            }
            open = next;
        }
        return entries.stream().map(e -> {
            Record by = standingUndo(e.id(), undosOf, new HashSet<>());
            return by == null ? e : e.withUndone(new Undone(by.get(AUDIT_ENTRY.ID),
                    by.get(AUDIT_ENTRY.OCCURRED_AT).toInstant(), by.get(APP_USER.DISPLAY_NAME)));
        }).toList();
    }

    /** The latest undo of an entry that is not undone itself; null if the entry stands. */
    private static Record standingUndo(long id, Map<Long, List<Record>> undosOf, Set<Long> visiting) {
        if (!visiting.add(id)) {
            return null;
        }
        List<Record> undos = undosOf.getOrDefault(id, List.of());
        for (int i = undos.size() - 1; i >= 0; i--) {
            Record undo = undos.get(i);
            if (standingUndo(undo.get(AUDIT_ENTRY.ID), undosOf, visiting) == null) {
                return undo;
            }
        }
        return null;
    }

    /**
     * The latest entry of the record after the given one that changed one of the fields (requirement 132: the
     * message of a refused undo names it), or empty.
     */
    Optional<Entry> laterChange(Entry entry, Set<String> fields) {
        return entries(select().where(AUDIT_ENTRY.TABLE_NAME.eq(entry.table()),
                        AUDIT_ENTRY.RECORD_ID.eq(entry.recordId()), AUDIT_ENTRY.ID.gt(entry.id()),
                        AUDIT_ENTRY.ACTION.in("UPDATE", "UNDO"))
                .orderBy(AUDIT_ENTRY.OCCURRED_AT.desc(), AUDIT_ENTRY.ID.desc()).limit(50).fetch()).stream()
                .filter(e -> e.changes().stream().anyMatch(c -> fields.contains(c.field())))
                .findFirst();
    }

    /** Names the records that changed fields refer to, one query per table (requirement 124). */
    private List<Entry> withReferenceLabels(List<Entry> entries) {
        Map<String, Set<Long>> ids = new HashMap<>();
        for (Entry e : entries) {
            for (FieldChange c : e.changes()) {
                String table = REFERENCES.get(c.field());
                if (table != null) {
                    for (Object value : new Object[] {c.oldValue(), c.newValue()}) {
                        if (value instanceof Number n) {
                            ids.computeIfAbsent(table, k -> new HashSet<>()).add(n.longValue());
                        }
                    }
                }
            }
        }
        if (ids.isEmpty()) {
            return entries;
        }
        Map<String, Map<Long, String>> labels = new HashMap<>();
        ids.forEach((table, set) -> labels.put(table, labels(table, set)));
        return entries.stream().map(e -> e.withChanges(e.changes().stream().map(c -> {
            Map<Long, String> names = labels.getOrDefault(REFERENCES.getOrDefault(c.field(), ""), Map.of());
            return new FieldChange(c.field(), c.oldValue(), c.newValue(), label(names, c.oldValue()),
                    label(names, c.newValue()));
        }).toList())).toList();
    }

    private static String label(Map<Long, String> names, Object value) {
        return value instanceof Number n ? names.get(n.longValue()) : null;
    }

    /** Short names of records of the tables that have one; deleted records keep no name. */
    private Map<Long, String> labels(String table, Set<Long> ids) {
        return switch (table) {
            case "lease" -> names(LEASE, LEASE.ID, LEASE.REFERENCE, ids);
            case "property" -> names(PROPERTY, PROPERTY.ID, PROPERTY.NAME, ids);
            case "unit" -> names(UNIT, UNIT.ID, UNIT.NAME, ids);
            case "building" -> names(BUILDING, BUILDING.ID, BUILDING.NAME, ids);
            case "cost_type" -> names(COST_TYPE, COST_TYPE.ID, COST_TYPE.NAME, ids);
            case "managed_bank_account" -> names(MANAGED_BANK_ACCOUNT, MANAGED_BANK_ACCOUNT.ID,
                    MANAGED_BANK_ACCOUNT.NAME, ids);
            case "bill" -> names(BILL, BILL.ID, BILL.INVOICE_NUMBER, ids);
            case "app_user" -> names(APP_USER, APP_USER.ID, APP_USER.DISPLAY_NAME, ids);
            case "document" -> names(DOCUMENT, DOCUMENT.ID, DOCUMENT.FILE_NAME, ids);
            case "community" -> names(COMMUNITY, COMMUNITY.ID, COMMUNITY.NAME, ids);
            default -> Map.of();
        };
    }

    private Map<Long, String> names(Table<?> table, Field<Long> id, Field<String> name, Set<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(id, name).from(table).where(id.in(ids)).forEach(r -> {
            if (r.value2() != null) {
                names.put(r.value1(), r.value2());
            }
        });
        return names;
    }
}
