package org.opentenancy.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestcontainersConfiguration;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Checks the database catalog so that no table can be added without tenant isolation (ADR-002):
 * every table in the application schema is either tenant-scoped (column {@code tenant_id} with
 * default, row-level security enabled and forced, policy {@code tenant_isolation}) or explicitly
 * listed as an exception here.
 */
@IntegrationTest
class RowLevelSecurityCoverageTest {

    private static final String SCHEMA = "public";

    /** Tables without a {@code tenant_id} column; each needs a reason. */
    private static final Set<String> TABLES_WITHOUT_TENANT_COLUMN = Set.of(
            // The tenant itself; its policy compares the primary key with the current tenant.
            "organization",
            // Job locks of ShedLock (ADR-007), not tenant-scoped.
            "shedlock",
            // Liquibase bookkeeping, owned by the migration role, not accessible to the app role.
            "databasechangelog",
            "databasechangeloglock",
            // Rules of the audit log (ADR-017), the same for every organization; not accessible to the app role.
            "audit_column_rule",
            "audit_parent",
            // Backup problems of the installation (requirement 083); no organization's data, no personal data.
            "installation_alert");

    /** Tables that are not tenant-scoped at all and therefore have no row-level security. */
    private static final Set<String> TABLES_WITHOUT_ROW_LEVEL_SECURITY = Set.of(
            "shedlock",
            "databasechangelog",
            "databasechangeloglock",
            "audit_column_rule",
            "audit_parent",
            "installation_alert");

    private static final String TENANT_FUNCTION = "current_tenant_id()";


    private record TableInfo(String name, boolean rowSecurity, boolean forceRowSecurity) {
    }

    @Autowired
    private TestDatabase database;

    private DSLContext owner;

    @BeforeEach
    void useOwnerConnection() {
        owner = database.asOwner();
    }

    @Test
    void everyTableIsTenantScopedOrAnExplicitException() {
        var tablesWithoutTenantColumn = tables().stream()
                .map(TableInfo::name)
                .filter(table -> !hasTenantColumn(table))
                .toList();

        assertThat(tablesWithoutTenantColumn)
                .as("tables without tenant_id must be listed in TABLES_WITHOUT_TENANT_COLUMN")
                .isNotEmpty()
                .allMatch(TABLES_WITHOUT_TENANT_COLUMN::contains);
    }

    @Test
    void tenantColumnsDefaultToTheCurrentTenant() {
        for (var table : tables()) {
            if (hasTenantColumn(table.name())) {
                assertThat(tenantColumnDefault(table.name()))
                        .as("default of %s.tenant_id", table.name())
                        .isEqualTo(TENANT_FUNCTION);
            }
        }
    }

    @Test
    void rowLevelSecurityIsEnabledAndForced() {
        for (var table : tables()) {
            if (!TABLES_WITHOUT_ROW_LEVEL_SECURITY.contains(table.name())) {
                assertThat(table.rowSecurity())
                        .as("ENABLE ROW LEVEL SECURITY on %s", table.name())
                        .isTrue();
                assertThat(table.forceRowSecurity())
                        .as("FORCE ROW LEVEL SECURITY on %s", table.name())
                        .isTrue();
            }
        }
    }

    @Test
    void everyProtectedTableHasATenantIsolationPolicy() {
        for (var table : tables()) {
            if (TABLES_WITHOUT_ROW_LEVEL_SECURITY.contains(table.name())) {
                continue;
            }
            var policy = owner.fetchOptional("""
                    SELECT qual, with_check FROM pg_policies
                    WHERE schemaname = ? AND tablename = ? AND policyname = 'tenant_isolation'
                      AND cmd = 'ALL'
                    """, SCHEMA, table.name());

            assertThat(policy)
                    .as("policy tenant_isolation on %s", table.name())
                    .isPresent();
            // Exactly the comparison with the current tenant: "... OR true" would pass a contains check (req. 089).
            String expected = "organization".equals(table.name())
                    ? "(id = " + TENANT_FUNCTION + ")"
                    : "(tenant_id = " + TENANT_FUNCTION + ")";
            assertThat(policy.orElseThrow().get("qual", String.class))
                    .as("USING clause of tenant_isolation on %s", table.name())
                    .isEqualTo(expected);
            assertThat(policy.orElseThrow().get("with_check", String.class))
                    .as("WITH CHECK clause of tenant_isolation on %s", table.name())
                    .isEqualTo(expected);
        }
    }

    /**
     * Permissive policies are combined with OR, so any further policy that applies to the application role would widen
     * tenant_isolation (requirement 089). Only the lookups of the SECURITY DEFINER functions, which run as the owner
     * role, may have other policies.
     */
    @Test
    void noOtherPolicyWidensTheAccessOfTheApplication() {
        var others = owner.fetch("""
                SELECT tablename, policyname, roles::text AS roles FROM pg_policies
                WHERE schemaname = ? AND policyname <> 'tenant_isolation'
                """, SCHEMA);
        // The owner of the schema runs the migrations and the SECURITY DEFINER lookup functions ("ot" in production).
        String ownerRole = owner.fetchOne("SELECT tableowner FROM pg_tables WHERE schemaname = ? AND tablename = ?",
                SCHEMA, "app_user").get(0, String.class);
        assertThat(ownerRole).isNotEqualTo(TestcontainersConfiguration.APP_USERNAME);
        for (var policy : others) {
            assertThat(policy.get("roles", String.class))
                    .as("roles of policy %s on %s", policy.get("policyname"), policy.get("tablename"))
                    .isEqualTo("{" + ownerRole + "}");
        }
        assertThat(others.stream().map(r -> r.get("tablename", String.class) + "." + r.get("policyname", String.class)))
                .as("policies besides tenant_isolation; each needs a reason")
                .containsExactlyInAnyOrder("app_user.login_lookup", "invitation.token_lookup",
                        "portal_access.token_lookup", "portal_account.login_lookup",
                        // The local login of the desktop app (requirement 100) through local_login().
                        "local_user_credential.login_lookup");
    }

    /** The application connects as a role that can neither bypass row-level security nor act as superuser. */
    @Test
    void theApplicationRoleCannotBypassRowLevelSecurity() {
        var role = owner.fetchOne("SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = ?",
                TestcontainersConfiguration.APP_USERNAME);
        assertThat(role).as("role of the application").isNotNull();
        assertThat(role.get("rolsuper", Boolean.class)).isFalse();
        assertThat(role.get("rolbypassrls", Boolean.class)).isFalse();
    }

    @Test
    void exceptionListsContainNoStaleEntries() {
        var names = tables().stream().map(TableInfo::name).toList();

        assertThat(names).containsAll(TABLES_WITHOUT_TENANT_COLUMN)
                .containsAll(TABLES_WITHOUT_ROW_LEVEL_SECURITY);
    }

    private List<TableInfo> tables() {
        return owner.fetch("""
                SELECT c.relname, c.relrowsecurity, c.relforcerowsecurity
                FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relkind IN ('r', 'p')
                ORDER BY c.relname
                """, SCHEMA)
                .map(r -> new TableInfo(
                        r.get(0, String.class), r.get(1, Boolean.class), r.get(2, Boolean.class)));
    }

    private boolean hasTenantColumn(String table) {
        return owner.fetchExists(owner.selectOne()
                .from("information_schema.columns")
                .where("table_schema = ? AND table_name = ? AND column_name = 'tenant_id'",
                        SCHEMA, table));
    }

    private String tenantColumnDefault(String table) {
        return owner.fetchOptional("""
                SELECT column_default FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ? AND column_name = 'tenant_id'
                """, SCHEMA, table)
                .map(r -> r.get(0, String.class))
                .orElse(null);
    }
}
