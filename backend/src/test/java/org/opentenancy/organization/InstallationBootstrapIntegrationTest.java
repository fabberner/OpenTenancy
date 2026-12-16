package org.opentenancy.organization;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestcontainersConfiguration;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The database functions of the first start (requirement 081, changeset 0100) on a new, empty database migrated
 * with the context {@code main} only, as a self-hosted installation: the first call creates the organization with
 * its cost types, later calls create nothing; an expired first invitation is replaced.
 */
@IntegrationTest
class InstallationBootstrapIntegrationTest {

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void anEmptyInstallationGetsExactlyOneOrganization() throws Exception {
        String url = emptyDatabase();
        try (Connection connection = DriverManager.getConnection(url, TestcontainersConfiguration.APP_USERNAME,
                TestcontainersConfiguration.APP_PASSWORD)) {
            DSLContext dsl = DSL.using(connection, SQLDialect.POSTGRES);
            assertThat(awaitingAdmin(dsl)).isNull();

            Long tenant = dsl.select(DSL.field("bootstrap_organization(?, ?)", Long.class, "Hausverwaltung Müller",
                    "de")).fetchOne(0, Long.class);
            assertThat(tenant).isNotNull();
            assertThat(dsl.select(DSL.field("bootstrap_organization(?, ?)", Long.class, "Zweite", "en"))
                    .fetchOne(0, Long.class)).isNull();

            dsl.execute("select set_config('app.tenant_id', ?, false)", tenant.toString());
            assertThat(dsl.fetchValue("select name from organization")).isEqualTo("Hausverwaltung Müller");
            assertThat(dsl.fetchCount(DSL.table("organization"))).isEqualTo(1);
            assertThat(dsl.fetchCount(DSL.table("cost_type"))).isPositive();
            // No demo data (context main only).
            assertThat(dsl.fetchCount(DSL.table("property"))).isZero();
            assertThat(dsl.fetchCount(DSL.table("app_user"))).isZero();

            // Without administrator and invitation the organization waits for one.
            assertThat(awaitingAdmin(dsl)).isEqualTo(tenant);
            dsl.execute("insert into invitation (email, roles, token_hash, expires_at, created_at, updated_at) "
                    + "values ('chef@example.com', array['ADMIN']::varchar(20)[], ?, now() + interval '7 days', "
                    + "now(), now())", "a".repeat(64));
            assertThat(awaitingAdmin(dsl)).isNull();
            dsl.execute("update invitation set expires_at = now() - interval '1 minute'");
            assertThat(awaitingAdmin(dsl)).isEqualTo(tenant);
        }
    }

    private static Long awaitingAdmin(DSLContext dsl) {
        return dsl.select(DSL.field("organization_awaiting_admin()", Long.class)).fetchOne(0, Long.class);
    }

    /** A new database in the test container, migrated like a self-hosted installation. */
    private String emptyDatabase() throws SQLException, liquibase.exception.LiquibaseException {
        String name = "installation_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword())) {
            admin.createStatement().execute("CREATE DATABASE " + name);
        }
        String url = postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/" + name);
        try (Connection owner = DriverManager.getConnection(url, postgres.getUsername(), postgres.getPassword());
                Liquibase liquibase = new Liquibase("db/changelog/db.changelog-master.xml",
                        new ClassLoaderResourceAccessor(), DatabaseFactory.getInstance()
                                .findCorrectDatabaseImplementation(new JdbcConnection(owner)))) {
            liquibase.update("main");
        }
        return url;
    }
}
