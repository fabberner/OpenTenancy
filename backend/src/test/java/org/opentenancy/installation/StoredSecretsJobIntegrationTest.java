package org.opentenancy.installation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.METERING_SERVICE;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.shared.crypto.SecretBox;
import org.springframework.beans.factory.annotation.Autowired;

/** Stored passwords that cannot be read any more (requirement 211, decision 596). */
@IntegrationTest
class StoredSecretsJobIntegrationTest {

    /** Encrypted with a key this installation does not have. */
    private static final String FOREIGN = "v1:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Autowired
    private StoredSecretsJob job;

    @Autowired
    private SecretBox secrets;

    @Autowired
    private TestDatabase database;

    @Test
    void administratorsLearnOnceThatPasswordsMustBeEnteredAgain() {
        long tenant = database.createOrganization("Schlüssel " + UUID.randomUUID());
        database.createUser(tenant, "ADMIN");
        long service = database.asOwner().insertInto(METERING_SERVICE).set(METERING_SERVICE.TENANT_ID, tenant)
                .set(METERING_SERVICE.NAME, "Messdienst").set(METERING_SERVICE.AUTH_TYPE, "BASIC")
                .set(METERING_SERVICE.BASE_URL, "https://example.com").set(METERING_SERVICE.USERNAME, "user")
                .set(METERING_SERVICE.SECRET, secrets.encrypt("password")).returning(METERING_SERVICE.ID)
                .fetchSingle().getId();
        job.run();
        assertThat(problems(tenant)).isZero();

        secret(service, FOREIGN);
        job.run();
        job.run();
        assertThat(problems(tenant)).isEqualTo(1);
        assertThat(database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant),
                NOTIFICATION.KIND.eq("OPERATING_PROBLEM"))).isEqualTo(1);

        secret(service, secrets.encrypt("entered again"));
        job.run();
        assertThat(problems(tenant)).isZero();
    }

    private void secret(long service, String value) {
        database.asOwner().update(METERING_SERVICE).set(METERING_SERVICE.SECRET, value)
                .where(METERING_SERVICE.ID.eq(service)).execute();
    }

    private int problems(long tenant) {
        return database.asOwner().fetchCount(OPERATING_PROBLEM, OPERATING_PROBLEM.TENANT_ID.eq(tenant),
                OPERATING_PROBLEM.CODE.eq("SECRET_KEY"));
    }
}
