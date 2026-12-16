package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_RUN;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;

/** Runs created before the flow open at the step their state implies (requirement 147, changeset 0122). */
@IntegrationTest
class StatementFlowMigrationTest {

    @Autowired
    private TestDatabase database;

    @Test
    void finalizedRunsStartAtSixCalculatedAtFiveOthersAtTwo() throws IOException {
        DSLContext owner = database.asOwner();
        long tenant = database.createOrganization("Flow " + UUID.randomUUID());
        long property = owner.insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, "Flow")
                .set(PROPERTY.STREET, "Weg").set(PROPERTY.HOUSE_NUMBER, "1").set(PROPERTY.ZIP_CODE, "10115")
                .set(PROPERTY.CITY, "Berlin").returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        long draft = run(owner, tenant, property, 2021, "DRAFT", null);
        long calculated = run(owner, tenant, property, 2022, "DRAFT", OffsetDateTime.now());
        long finalized = run(owner, tenant, property, 2023, "FINAL", OffsetDateTime.now());

        // The UPDATE of the changeset, applied to the rows as they were before it.
        String changeset = new ClassPathResource("db/changelog/changes/0122-statement-flow.xml")
                .getContentAsString(StandardCharsets.UTF_8);
        String update = changeset.substring(changeset.indexOf("UPDATE utility_statement_run"),
                changeset.indexOf("ELSE 2 END;") + "ELSE 2 END".length());
        owner.execute(update + " WHERE tenant_id = " + tenant);

        assertThat(step(owner, draft)).isEqualTo((short) 2);
        assertThat(step(owner, calculated)).isEqualTo((short) 5);
        assertThat(step(owner, finalized)).isEqualTo((short) 6);
    }

    private static long run(DSLContext owner, long tenant, long property, int year, String status,
            OffsetDateTime calculatedAt) {
        return owner.insertInto(UTILITY_STATEMENT_RUN).set(UTILITY_STATEMENT_RUN.TENANT_ID, tenant)
                .set(UTILITY_STATEMENT_RUN.PROPERTY_ID, property)
                .set(UTILITY_STATEMENT_RUN.PERIOD_FROM, LocalDate.of(year, 1, 1))
                .set(UTILITY_STATEMENT_RUN.PERIOD_TO, LocalDate.of(year, 12, 31))
                .set(UTILITY_STATEMENT_RUN.STATUS, status)
                .set(UTILITY_STATEMENT_RUN.CALCULATED_AT, calculatedAt)
                .set(UTILITY_STATEMENT_RUN.CURRENT_STEP, (short) 1)
                .returning(UTILITY_STATEMENT_RUN.ID).fetchSingle(UTILITY_STATEMENT_RUN.ID);
    }

    private static Short step(DSLContext owner, long run) {
        return owner.select(UTILITY_STATEMENT_RUN.CURRENT_STEP).from(UTILITY_STATEMENT_RUN)
                .where(UTILITY_STATEMENT_RUN.ID.eq(run)).fetchSingle(UTILITY_STATEMENT_RUN.CURRENT_STEP);
    }
}
