package org.opentenancy;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Test data setup with the owner role, which bypasses row-level security (superuser in the
 * container). Never used by the application code under test.
 */
public class TestDatabase {

    /** A user created for a test, with its Keycloak subject. */
    public record TestUser(long userId, long tenantId, String subject) {
    }

    private final DSLContext owner;

    TestDatabase(PostgreSQLContainer postgres) {
        var dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        this.owner = DSL.using(dataSource, SQLDialect.POSTGRES);
    }

    public DSLContext asOwner() {
        return owner;
    }

    public long createOrganization(String name) {
        return owner.insertInto(ORGANIZATION)
                .set(ORGANIZATION.NAME, name)
                .returning(ORGANIZATION.ID)
                .fetchSingle(ORGANIZATION.ID);
    }

    public TestUser createUser(long tenantId, String... roles) {
        String subject = UUID.randomUUID().toString();
        long userId = owner.insertInto(APP_USER)
                .set(APP_USER.TENANT_ID, tenantId)
                .set(APP_USER.SUBJECT, subject)
                .returning(APP_USER.ID)
                .fetchSingle(APP_USER.ID);
        for (String role : roles) {
            owner.insertInto(USER_ROLE)
                    .set(USER_ROLE.USER_ID, userId)
                    .set(USER_ROLE.TENANT_ID, tenantId)
                    .set(USER_ROLE.ROLE, role)
                    .execute();
        }
        return new TestUser(userId, tenantId, subject);
    }
}
