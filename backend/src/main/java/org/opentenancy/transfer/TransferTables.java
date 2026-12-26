package org.opentenancy.transfer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.jooq.Public;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.ForeignKey;
import org.jooq.Table;
import org.jooq.UniqueKey;
import org.springframework.stereotype.Component;

/**
 * The tables of the transfer (ADR-048) from the generated jOOQ schema: every table with {@code tenant_id} except
 * technical tables and logins, in the order of their foreign keys, with the references that point to other tables.
 */
@Component
class TransferTables {

    /**
     * Not exported: delivery state, logs, jobs, the transfer itself, mailboxes and the Paperless-ngx connection (their
     * secrets stay here), the job state of exports to Paperless, and the automatic export with its password.
     */
    private static final Set<String> TECHNICAL = Set.of("audit_entry", "data_transfer", "notification",
            "notification_preference", "outgoing_email", "bulk_run", "bulk_run_item", "organization_setup",
            "contact_export", "report_export", "mailbox", "paperless_connection", "paperless_inbox_state",
            "paperless_export", "paperless_export_item", "export_schedule", "job_state",
            "operating_problem");
    /** Exported for reference but not imported: the files of applicants are not part of the export. */
    private static final Set<String> WITHOUT_FILES = Set.of("applicant_document");
    /** Exported for reference but not imported: people get their logins again by invitation (ADR-048). */
    static final Set<String> LOGINS = Set.of("app_user", "user_role", "user_picture", "local_user_credential",
            "invitation", "portal_account", "portal_access");
    /** Set by the database: audit fields and the version (ADR-013). */
    static final Set<String> MANAGED_COLUMNS = Set.of("id", "tenant_id", "created_at", "created_by", "updated_at",
            "updated_by", "version");

    /** A foreign key of a transferred table: the local column and the table it points to. */
    record Reference(Field<?> field, String target, boolean nullable) {
    }

    /** A transferred table: its references and unique keys (for rows the organization has already). */
    record TransferTable(Table<?> table, List<Reference> references, List<UniqueKey<?>> uniqueKeys) {

        String name() {
            return table.getName();
        }
    }

    private final List<TransferTable> exported;
    private final List<TransferTable> imported;
    private final Set<String> generatedColumns;

    TransferTables(DSLContext dsl) {
        List<Table<?>> tenantTables = Public.PUBLIC.getTables().stream()
                .filter(t -> t.field("tenant_id") != null && t.field("id") != null)
                .filter(t -> TECHNICAL.stream().noneMatch(name -> t.getName().equals(name)
                        || t.getName().startsWith(name + "_2") || t.getName().equals(name + "_default")))
                .sorted(Comparator.comparing(Table::getName))
                .toList();
        Map<String, Table<?>> byName = new LinkedHashMap<>();
        tenantTables.forEach(t -> byName.put(t.getName(), t));
        Map<String, TransferTable> all = new LinkedHashMap<>();
        for (Table<?> table : tenantTables) {
            all.put(table.getName(), new TransferTable(table, references(table), uniqueKeys(table)));
        }
        this.exported = List.copyOf(all.values());
        this.imported = ordered(all.values().stream().filter(t -> !LOGINS.contains(t.name()))
                .filter(t -> !WITHOUT_FILES.contains(t.name())).toList());
        this.generatedColumns = Set.copyOf(dsl.fetch(
                "select table_name || '.' || column_name from information_schema.columns "
                        + "where table_schema = 'public' and is_generated = 'ALWAYS'")
                .getValues(0, String.class));
    }

    /** All tables of the export, by name. */
    List<TransferTable> exported() {
        return exported;
    }

    /** The tables of the import, each after the tables it refers to (cycles: see {@link #deferred}). */
    List<TransferTable> imported() {
        return imported;
    }

    /** Computed columns (e.g. a display name) cannot be written. */
    boolean generated(String table, String column) {
        return generatedColumns.contains(table + "." + column);
    }

    /**
     * Whether a reference points to a table that comes later in the import order (a cycle or a self reference): it is
     * inserted empty and set once all rows exist.
     */
    boolean deferred(TransferTable table, Reference reference) {
        int own = position(table.name());
        int target = position(reference.target());
        return target >= own;
    }

    private int position(String table) {
        for (int i = 0; i < imported.size(); i++) {
            if (imported.get(i).name().equals(table)) {
                return i;
            }
        }
        return -1;
    }

    private static List<Reference> references(Table<?> table) {
        List<Reference> references = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ForeignKey<?, ?> key : table.getReferences()) {
            for (Field<?> field : key.getFields()) {
                if (field.getName().equals("tenant_id") || MANAGED_COLUMNS.contains(field.getName())
                        || !seen.add(field.getName())) {
                    continue;
                }
                references.add(new Reference(field, key.getKey().getTable().getName(),
                        field.getDataType().nullable()));
            }
        }
        return references;
    }

    private static List<UniqueKey<?>> uniqueKeys(Table<?> table) {
        return table.getKeys().stream().filter(k -> !k.isPrimary())
                .filter(k -> k.getFields().stream().noneMatch(f -> f.getName().equals("id")))
                .<UniqueKey<?>>map(k -> k).toList();
    }

    /**
     * Orders the tables so that each comes after the tables it refers to by a required reference; optional
     * references may point forward (deferred). Remaining cycles keep the alphabetical order.
     */
    private static List<TransferTable> ordered(List<TransferTable> tables) {
        Map<String, TransferTable> byName = new LinkedHashMap<>();
        tables.forEach(t -> byName.put(t.name(), t));
        Map<String, Set<String>> requires = new HashMap<>();
        Map<String, Set<String>> prefers = new HashMap<>();
        for (TransferTable table : tables) {
            Set<String> required = new LinkedHashSet<>();
            Set<String> preferred = new LinkedHashSet<>();
            for (Reference reference : table.references()) {
                if (!byName.containsKey(reference.target()) || reference.target().equals(table.name())) {
                    continue;
                }
                (reference.nullable() ? preferred : required).add(reference.target());
            }
            requires.put(table.name(), required);
            prefers.put(table.name(), preferred);
        }
        List<TransferTable> result = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        while (result.size() < tables.size()) {
            // A table whose references are all placed; in a cycle the one that most other open tables refer to (a
            // property before its documents), so that the reference broken is the one of the less central table.
            TransferTable next = null;
            int best = -1;
            for (TransferTable table : tables) {
                if (placed.contains(table.name()) || !placed.containsAll(requires.get(table.name()))) {
                    continue;
                }
                if (placed.containsAll(prefers.get(table.name()))) {
                    next = table;
                    break;
                }
                int dependents = 0;
                for (TransferTable other : tables) {
                    if (!placed.contains(other.name()) && other != table
                            && (requires.get(other.name()).contains(table.name())
                                    || prefers.get(other.name()).contains(table.name()))) {
                        dependents++;
                    }
                }
                if (dependents > best) {
                    best = dependents;
                    next = table;
                }
            }
            if (next == null) {
                next = tables.stream().filter(t -> !placed.contains(t.name())).findFirst().orElseThrow();
            }
            result.add(next);
            placed.add(next.name());
        }
        return List.copyOf(result);
    }
}
