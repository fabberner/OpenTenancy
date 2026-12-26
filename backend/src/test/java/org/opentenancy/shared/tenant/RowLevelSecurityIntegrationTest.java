package org.opentenancy.shared.tenant;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.RESOLVE_APP_USER;
import static org.opentenancy.jooq.Tables.USER_ROLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.jooq.impl.DSL.field;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.jooq.DSLContext;
import org.springframework.dao.DataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Tenant isolation on database level (ADR-002), using the application's DSLContext, i.e. the
 * {@code ot_app} role and the tenant-aware data source. A pool of one connection makes sure the
 * same physical connection is reused across tenants.
 */
@IntegrationTest
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=1")
class RowLevelSecurityIntegrationTest {

    @Autowired
    private DSLContext dsl;

    @Autowired
    private TestDatabase database;

    private long tenantA;
    private long tenantB;
    private TestUser userA;
    private TestUser userB;

    @BeforeEach
    void createTwoOrganizations() {
        tenantA = database.createOrganization("Org A " + UUID.randomUUID());
        tenantB = database.createOrganization("Org B " + UUID.randomUUID());
        userA = database.createUser(tenantA, "ADMIN");
        userB = database.createUser(tenantB, "MANAGER");
    }

    @Test
    void applicationRoleIsNotExemptFromRowLevelSecurity() {
        var role = dsl.select(field("rolsuper", Boolean.class), field("rolbypassrls", Boolean.class))
                .from("pg_roles")
                .where(field("rolname").eq(field("current_user")))
                .fetchSingle();

        assertThat(role.value1()).isFalse();
        assertThat(role.value2()).isFalse();
    }

    /** ADR-066: a plan made for one organization is not used for another one of a different size. */
    @Test
    void statementsArePlannedForTheOrganizationTheyRunFor() {
        assertThat(dsl.fetchValue("SHOW plan_cache_mode")).isEqualTo("force_custom_plan");
    }

    @Test
    void withoutTenantNoRowsAreVisible() {
        assertThat(dsl.fetchCount(ORGANIZATION)).isZero();
        assertThat(dsl.fetchCount(APP_USER)).isZero();
        assertThat(dsl.fetchCount(USER_ROLE)).isZero();
    }

    @Test
    void tenantSeesOnlyItsOwnRows() {
        TenantContext.callWithTenant(tenantA, () -> {
            assertThat(dsl.select(ORGANIZATION.ID).from(ORGANIZATION).fetch(ORGANIZATION.ID))
                    .containsExactly(tenantA);
            assertThat(dsl.select(APP_USER.ID).from(APP_USER).fetch(APP_USER.ID))
                    .containsExactly(userA.userId());
            assertThat(dsl.select(USER_ROLE.ROLE).from(USER_ROLE).fetch(USER_ROLE.ROLE))
                    .containsExactly("ADMIN");
            return null;
        });
    }

    @Test
    void tenantCannotChangeRowsOfAnotherTenant() {
        int updated = TenantContext.callWithTenant(tenantA, () -> dsl.update(ORGANIZATION)
                .set(ORGANIZATION.NAME, "hijacked")
                .where(ORGANIZATION.ID.eq(tenantB))
                .execute());

        assertThat(updated).isZero();
        assertThat(database.asOwner().select(ORGANIZATION.NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(tenantB)).fetchSingle(ORGANIZATION.NAME))
                .startsWith("Org B");
    }

    @Test
    void tenantCannotInsertRowsForAnotherTenant() {
        assertThatThrownBy(() -> TenantContext.callWithTenant(tenantA, () -> dsl.insertInto(APP_USER)
                .set(APP_USER.TENANT_ID, tenantB)
                .set(APP_USER.SUBJECT, UUID.randomUUID().toString())
                .execute()))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("row-level security policy");
    }

    @Test
    void insertedRowsGetTheCurrentTenantByDefault() {
        String subject = UUID.randomUUID().toString();
        TenantContext.callWithTenant(tenantA, () -> dsl.insertInto(APP_USER)
                .set(APP_USER.SUBJECT, subject)
                .execute());

        assertThat(database.asOwner().select(APP_USER.TENANT_ID).from(APP_USER)
                .where(APP_USER.SUBJECT.eq(subject)).fetchSingle(APP_USER.TENANT_ID))
                .isEqualTo(tenantA);
    }

    @Test
    void tenantDoesNotLeakToTheNextUseOfAPooledConnection() {
        TenantContext.callWithTenant(tenantA, () -> dsl.fetchCount(ORGANIZATION));

        assertThat(dsl.fetchCount(ORGANIZATION)).isZero();
        TenantContext.callWithTenant(tenantB, () -> {
            assertThat(dsl.select(ORGANIZATION.ID).from(ORGANIZATION).fetch(ORGANIZATION.ID))
                    .containsExactly(tenantB);
            return null;
        });
    }

    @Test
    void loginLookupResolvesUsersWithoutTenant() {
        var resolved = dsl.selectFrom(RESOLVE_APP_USER(userB.subject())).fetchSingle();

        assertThat(resolved.getUserId()).isEqualTo(userB.userId());
        assertThat(resolved.getTenantId()).isEqualTo(tenantB);
    }
}
