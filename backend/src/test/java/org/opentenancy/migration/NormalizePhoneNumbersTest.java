package org.opentenancy.migration;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import org.jooq.Record2;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Changeset 0061: existing phone numbers in the international format, invalid ones unchanged (ADR-023). */
@IntegrationTest
class NormalizePhoneNumbersTest {

    @Autowired
    private TestDatabase database;

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void normalizesValidNumbersAndKeepsInvalidOnes() throws Exception {
        long tenant = database.createOrganization("Phone numbers " + System.nanoTime());
        long valid = contact(tenant, "030 1234567", "0171/7654321");
        long mixed = contact(tenant, "see note", "+49 (0)172 5550000");
        long none = contact(tenant, null, null);

        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            var liquibaseDatabase = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            new NormalizePhoneNumbers().execute(liquibaseDatabase);
            liquibaseDatabase.commit(); // Liquibase commits after each changeset
        }

        assertThat(phones(valid).intoArray()).containsExactly("+49 30 1234567", "+49 171 7654321");
        assertThat(phones(mixed).intoArray()).containsExactly("see note", "+49 172 5550000");
        assertThat(phones(none).intoArray()).containsExactly((Object) null, null);
    }

    private long contact(long tenant, String landline, String mobile) {
        return database.asOwner().insertInto(CONTACT)
                .set(CONTACT.TENANT_ID, tenant)
                .set(CONTACT.KIND, "PERSON")
                .set(CONTACT.LAST_NAME, "Muster")
                .set(CONTACT.PHONE_LANDLINE, landline)
                .set(CONTACT.PHONE_MOBILE, mobile)
                .returning(CONTACT.ID)
                .fetchSingle(CONTACT.ID);
    }

    private Record2<String, String> phones(long id) {
        return database.asOwner().select(CONTACT.PHONE_LANDLINE, CONTACT.PHONE_MOBILE)
                .from(CONTACT)
                .where(CONTACT.ID.eq(id))
                .fetchSingle();
    }
}
