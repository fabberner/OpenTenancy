package org.opentenancy.shared.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Checks the database catalog so that every table has the audit fields and the audit trigger
 * (ADR-013), unless it is listed as an exception here. Template: changeset 0006.
 */
@IntegrationTest
class AuditFieldsCoverageTest {

    private static final String SCHEMA = "public";

    private static final List<String> AUDIT_COLUMNS =
            List.of("created_at", "created_by", "updated_at", "updated_by", "version");

    /** Tables without audit fields; each needs a reason. */
    private static final Set<String> EXCEPTIONS = Set.of(
            // Job locks of ShedLock (ADR-007), maintained by the library.
            "shedlock",
            // Liquibase bookkeeping.
            "databasechangelog",
            "databasechangeloglock",
            // Rules of the audit log (ADR-017), maintained by migrations only.
            "audit_column_rule",
            "audit_parent");

    /** The audit log and its monthly partitions: append-only, with time and user of their own. */
    private static final String AUDIT_LOG_PREFIX = "audit_entry";

    @Autowired
    private TestDatabase database;

    private DSLContext owner;

    @BeforeEach
    void useOwnerConnection() {
        owner = database.asOwner();
    }

    @Test
    void everyTableHasTheAuditColumns() {
        for (String table : tablesToCheck()) {
            assertThat(columns(table)).as("audit columns of %s", table).containsAll(AUDIT_COLUMNS);
        }
    }

    @Test
    void everyTableHasTheAuditTrigger() {
        for (String table : tablesToCheck()) {
            boolean hasTrigger = owner.fetchExists(owner.selectOne()
                    .from("pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid "
                            + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                            + "JOIN pg_proc p ON p.oid = t.tgfoid")
                    .where("n.nspname = ? AND c.relname = ? AND t.tgname = 'audit_fields' "
                            + "AND p.proname = 'set_audit_fields' AND NOT t.tgisinternal", SCHEMA, table));
            assertThat(hasTrigger).as("trigger audit_fields on %s", table).isTrue();
        }
    }

    @Test
    void exceptionsContainNoStaleEntries() {
        assertThat(allTables()).containsAll(EXCEPTIONS);
    }

    private List<String> tablesToCheck() {
        return allTables().stream()
                .filter(table -> !EXCEPTIONS.contains(table) && !table.startsWith(AUDIT_LOG_PREFIX))
                .toList();
    }

    private List<String> allTables() {
        return owner.fetch("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relkind IN ('r', 'p') ORDER BY c.relname
                """, SCHEMA).getValues(0, String.class);
    }

    private List<String> columns(String table) {
        return owner.fetch("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ?
                """, SCHEMA, table).getValues(0, String.class);
    }
}
