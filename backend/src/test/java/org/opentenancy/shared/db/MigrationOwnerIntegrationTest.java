package org.opentenancy.shared.db;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.jooq.Record;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Migrations run without superuser (requirement 188, ADR-061): the schema and everything Liquibase created belong to
 * {@code ot_owner}, which is no superuser and cannot create roles or databases; the application role stays subject to
 * row-level security.
 */
@IntegrationTest
class MigrationOwnerIntegrationTest {

    @Autowired
    private TestDatabase database;

    @Test
    void theSchemaBelongsToTheOwnerRoleWithoutSuperuserRights() {
        Record owner = database.asOwner().fetchOne("""
                select rolsuper, rolbypassrls, rolcreaterole, rolcreatedb from pg_roles where rolname = 'ot_owner'""");
        assertThat(owner).isNotNull();
        assertThat(owner.get("rolsuper", Boolean.class)).isFalse();
        assertThat(owner.get("rolcreaterole", Boolean.class)).isFalse();
        assertThat(owner.get("rolcreatedb", Boolean.class)).isFalse();
        assertThat(owner.get("rolbypassrls", Boolean.class)).isTrue();

        assertThat(database.asOwner().fetchValue(
                "select pg_get_userbyid(nspowner) from pg_namespace where nspname = 'public'")).isEqualTo("ot_owner");
        assertThat(database.asOwner().fetch("""
                select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
                where n.nspname = 'public' and c.relkind in ('r', 'p', 'v', 'm', 'S')
                  and pg_get_userbyid(c.relowner) <> 'ot_owner'
                  and not exists (select from pg_depend d where d.objid = c.oid and d.deptype = 'e')""")
                .getValues(0, String.class)).as("relations not owned by ot_owner").isEmpty();
        assertThat(database.asOwner().fetch("""
                select p.proname from pg_proc p
                where p.pronamespace = 'public'::regnamespace and pg_get_userbyid(p.proowner) <> 'ot_owner'
                  and not exists (select from pg_depend d where d.objid = p.oid and d.deptype = 'e')""")
                .getValues(0, String.class)).as("functions not owned by ot_owner").isEmpty();

        Record app = database.asOwner().fetchOne(
                "select rolsuper, rolbypassrls from pg_roles where rolname = 'ot_app'");
        assertThat(app.get("rolsuper", Boolean.class)).isFalse();
        assertThat(app.get("rolbypassrls", Boolean.class)).isFalse();
    }
}
