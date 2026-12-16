package org.opentenancy.processes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.PROCESS;
import static org.opentenancy.jooq.Tables.PROCESS_STEP;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.time.Clock;

import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The processes of the demo data (requirement 225, L84): the changed move-out template and the running annual
 * inspection of Lindenhof, added once and only in the demo organization.
 */
@IntegrationTest
class DemoProcessesIntegrationTest {

    @Autowired
    private TestDatabase database;

    @Autowired
    private DSLContext dsl;

    @Autowired
    private ProcessTemplateService templates;

    @Autowired
    private ProcessService processes;

    @Autowired
    private Clock clock;

    @Test
    void changesTheMoveOutTemplateAndStartsTheAnnualInspectionOnce() {
        long demo = database.createOrganization(DemoProcesses.ORGANIZATION_NAME);
        long other = database.createOrganization("Hausverwaltung Andere " + System.nanoTime());
        database.createUser(demo, "MANAGER");
        database.createUser(other, "MANAGER");
        long lindenhof = property(demo);
        long otherLindenhof = property(other);
        DemoProcesses demoProcesses = new DemoProcesses(dsl, templates, processes, clock);

        demoProcesses.addProcesses();
        demoProcesses.addProcesses();

        ProcessTemplate moveOut = TenantContext.callWithTenant(demo, () -> templates.get(DemoProcesses.MOVE_OUT));
        assertThat(moveOut.changed()).isTrue();
        assertThat(moveOut.steps().getLast().title("de")).isEqualTo("Rauchmelder prüfen");
        assertThat(moveOut.steps().getLast().title("en")).isEqualTo("Check smoke detectors");
        assertThat(TenantContext.callWithTenant(other, () -> templates.get(DemoProcesses.MOVE_OUT).changed()))
                .isFalse();

        var inspection = database.asOwner().select(PROCESS.ID, PROCESS.STATUS).from(PROCESS)
                .where(PROCESS.PROPERTY_ID.eq(lindenhof), PROCESS.TEMPLATE_CODE.eq(DemoProcesses.ANNUAL_INSPECTION))
                .fetch();
        assertThat(inspection).hasSize(1);
        assertThat(inspection.getFirst().value2()).isEqualTo("RUNNING");
        assertThat(database.asOwner().fetchCount(PROCESS_STEP, PROCESS_STEP.PROCESS_ID.eq(inspection.getFirst()
                .value1()), PROCESS_STEP.STATUS.eq("DONE"))).isEqualTo(1);
        assertThat(database.asOwner().fetchCount(PROCESS, PROCESS.PROPERTY_ID.eq(otherLindenhof))).isZero();
    }

    private long property(long tenant) {
        long id = database.asOwner().insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant)
                .set(PROPERTY.NAME, DemoProcesses.PROPERTY_NAME).set(PROPERTY.STREET, "Lindenstraße")
                .set(PROPERTY.HOUSE_NUMBER, "12").set(PROPERTY.ZIP_CODE, "10969").set(PROPERTY.CITY, "Berlin")
                .returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        database.asOwner().insertInto(BUILDING).set(BUILDING.TENANT_ID, tenant).set(BUILDING.PROPERTY_ID, id)
                .set(BUILDING.NAME, "Haus A").set(BUILDING.HISTORIC_PRESERVATION, false).execute();
        return id;
    }
}
