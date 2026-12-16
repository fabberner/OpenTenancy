package org.opentenancy.shared.db;

import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.jooq.tables.records.OrganizationRecord;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * The audit trigger (ADR-013) sets created/updated fields and the version from the bound user,
 * using the organization table as example. Runs with the application's DSLContext; a pool of one
 * connection makes sure the same physical connection is reused across users.
 */
@IntegrationTest
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=1")
class AuditFieldsIntegrationTest {

    @Autowired
    private DSLContext dsl;

    @Autowired
    private TestDatabase database;

    private long tenant;
    private TestUser alice;
    private TestUser bob;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Audit " + UUID.randomUUID());
        alice = database.createUser(tenant, "ADMIN");
        bob = database.createUser(tenant, "MANAGER");
    }

    @Test
    void insertWithoutUserRecordsNoAuthorAndStartsWithVersionZero() {
        OrganizationRecord created = stored(tenant);

        assertThat(created.getCreatedBy()).isNull();
        assertThat(created.getUpdatedBy()).isNull();
        assertThat(created.getVersion()).isZero();
        assertThat(created.getUpdatedAt()).isEqualTo(created.getCreatedAt());
    }

    @Test
    void updateRecordsTheActingUserAndIncrementsTheVersion() {
        rename(alice, "First");
        OrganizationRecord afterFirst = stored(tenant);
        rename(bob, "Second");
        OrganizationRecord afterSecond = stored(tenant);

        assertThat(afterFirst.getUpdatedBy()).isEqualTo(alice.userId());
        assertThat(afterFirst.getVersion()).isEqualTo(1);
        assertThat(afterSecond.getUpdatedBy()).isEqualTo(bob.userId());
        assertThat(afterSecond.getVersion()).isEqualTo(2);
        assertThat(afterSecond.getCreatedBy()).isNull();
    }

    @Test
    void auditFieldsCannotBeSetByTheApplication() {
        OrganizationRecord before = stored(tenant);
        OffsetDateTime fakeTime = OffsetDateTime.parse("2000-01-01T00:00:00Z");

        TenantContext.callAsUser(tenant, alice.userId(), () -> dsl.update(ORGANIZATION)
                .set(ORGANIZATION.CREATED_AT, fakeTime)
                .set(ORGANIZATION.CREATED_BY, bob.userId())
                .set(ORGANIZATION.UPDATED_AT, fakeTime)
                .set(ORGANIZATION.UPDATED_BY, bob.userId())
                .set(ORGANIZATION.VERSION, 99)
                .where(ORGANIZATION.ID.eq(tenant))
                .execute());

        OrganizationRecord after = stored(tenant);
        assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
        assertThat(after.getCreatedBy()).isNull();
        assertThat(after.getUpdatedAt()).isNotEqualTo(fakeTime);
        assertThat(after.getUpdatedBy()).isEqualTo(alice.userId());
        assertThat(after.getVersion()).isEqualTo(1);
    }

    @Test
    void pooledConnectionDoesNotKeepThePreviousUser() {
        rename(alice, "By Alice");
        TenantContext.callWithTenant(tenant, () -> dsl.update(ORGANIZATION)
                .set(ORGANIZATION.NAME, "By the system")
                .where(ORGANIZATION.ID.eq(tenant))
                .execute());

        assertThat(stored(tenant).getUpdatedBy()).isNull();
    }

    private void rename(TestUser user, String name) {
        TenantContext.callAsUser(tenant, user.userId(), () -> dsl.update(ORGANIZATION)
                .set(ORGANIZATION.NAME, name)
                .where(ORGANIZATION.ID.eq(tenant))
                .execute());
    }

    private OrganizationRecord stored(long id) {
        return database.asOwner().selectFrom(ORGANIZATION).where(ORGANIZATION.ID.eq(id)).fetchSingle();
    }
}
