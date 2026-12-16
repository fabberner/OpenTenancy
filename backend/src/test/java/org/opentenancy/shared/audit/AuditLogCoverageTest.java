package org.opentenancy.shared.audit;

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
 * Every business table writes the audit log (requirement 025, ADR-017): a new table without the trigger
 * {@code audit_log} fails the build unless it is listed here with a reason.
 */
@IntegrationTest
class AuditLogCoverageTest {

    private static final String SCHEMA = "public";

    /** Tables without the audit trigger; each needs a reason. */
    private static final Set<String> EXCEPTIONS = Set.of(
            // Calculation results, written again on every calculation; their inputs are logged.
            "owner_statement_line",
            "owner_statement_item",
            "utility_statement_line",
            // Progress of a bulk run; the run itself and the changes of its items are logged.
            "bulk_run_item",
            // Not tenant-scoped: job locks, Liquibase bookkeeping, the rules of the audit log.
            "shedlock",
            "databasechangelog",
            "databasechangeloglock",
            "audit_column_rule",
            "audit_parent",
            // Backup problems of the installation (requirement 083): not tenant-scoped, written by a job only.
            "installation_alert",
            // Password hashes of the desktop app (requirement 100, ADR-041) must not be copied into the log.
            "local_user_credential",
            // Notifications (requirement 143, ADR-047): delivery state of events that are logged themselves.
            "notification",
            // State of the setup assistant (requirement 154): which steps were done, no business data.
            "organization_setup",
            // Exports and imports (requirement 155, ADR-048): job state with counts; the imported rows are logged.
            "data_transfer",
            // Automatic export (requirement 206): the row holds the encrypted password of the files.
            "export_schedule",
            // Nightly jobs and their problems (requirement 208): technical state, no business data.
            "job_state", "operating_problem",
            // Paperless-ngx connection (requirement 163): the row holds the encrypted API token.
            "paperless_connection",
            // State of the Paperless inbox job (requirement 164): last fetch and last document notified.
            "paperless_inbox_state",
            // Text of documents (requirement 167): derived from the stored file, rewritten by a job; copying the
            // text into the log would duplicate personal data without telling more than the document's own entry.
            "document_text",
            // Exports to Paperless-ngx (requirement 169): job state; the Paperless ID on the document is logged.
            "paperless_export", "paperless_export_item",
            // Consumption from metering companies (requirement 183): written by the nightly fetch or an import,
            // replaced by every newer delivery; the information sent is a document of the lease, logged there.
            "monthly_consumption", "consumption_information");

    @Autowired
    private TestDatabase database;

    private DSLContext owner;

    @BeforeEach
    void useOwnerConnection() {
        owner = database.asOwner();
    }

    @Test
    void everyBusinessTableHasTheAuditTrigger() {
        List<String> tables = owner.fetch("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relkind = 'r' AND c.relname NOT LIKE 'audit\\_entry%' ORDER BY c.relname
                """, SCHEMA).getValues(0, String.class);
        for (String table : tables) {
            if (EXCEPTIONS.contains(table)) {
                continue;
            }
            boolean hasTrigger = owner.fetchExists(owner.selectOne()
                    .from("pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid "
                            + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                            + "JOIN pg_proc p ON p.oid = t.tgfoid")
                    .where("n.nspname = ? AND c.relname = ? AND t.tgname = 'audit_log' "
                            + "AND p.proname = 'audit_log_row' AND NOT t.tgisinternal", SCHEMA, table));
            assertThat(hasTrigger).as("trigger audit_log on %s", table).isTrue();
        }
    }
}
