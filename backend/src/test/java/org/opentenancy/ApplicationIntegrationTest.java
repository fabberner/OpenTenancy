package org.opentenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class ApplicationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Test
    void healthEndpointIsPublicAndReportsUp() {
        assertThat(mvc.get().uri("/actuator/health"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void liquibaseAppliedAllChangesetsExceptDevSeed() {
        var ids = database.asOwner()
                .select(field("id", String.class))
                .from(table("databasechangelog"))
                .fetch(field("id", String.class));

        assertThat(ids)
                .contains("0000-baseline", "0001-app-role", "0002-tenant-context", "0003-organization-and-users")
                .doesNotContain("0004-dev-seed-organizations");
    }
}
