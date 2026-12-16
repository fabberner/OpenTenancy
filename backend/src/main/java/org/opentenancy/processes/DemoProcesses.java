package org.opentenancy.processes;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROCESS;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.opentenancy.processes.ProcessRepository.ProcessView;
import org.opentenancy.processes.ProcessRepository.StepView;
import org.opentenancy.processes.ProcessService.ObjectRef;
import org.opentenancy.processes.ProcessTemplateService.TemplateData;
import org.opentenancy.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Processes of the demo data (requirement 225, gap L84; from the plan of phase 10), only with profile "dev": an own
 * copy of the shipped template "Termination and move-out" with one more step "Check smoke detectors" (so the template
 * list shows a changed template), a running move-out of the lease of WE 11 in Lindenhof (it ends on 2026-12-31) and a
 * running annual inspection of Lindenhof in three weeks, both started with their first step done. Templates are
 * hashed and processes copy their steps in Java, which a changeset cannot do. Each part is added once: an own copy
 * or a process of the template on the object (in any state) is left as it is.
 */
@Component
@Profile("dev")
class DemoProcesses {

    private static final Logger LOG = LoggerFactory.getLogger(DemoProcesses.class);
    static final String ORGANIZATION_NAME = "Demo Property Management A";
    static final String MOVE_OUT = "TERMINATION";
    static final String ANNUAL_INSPECTION = "ANNUAL_INSPECTION";
    static final String PROPERTY_NAME = "Wohnanlage Lindenhof";
    static final String UNIT_NAME = "WE 11";

    private final DSLContext dsl;
    private final ProcessTemplateService templates;
    private final ProcessService processes;
    private final Clock clock;

    DemoProcesses(DSLContext dsl, ProcessTemplateService templates, ProcessService processes, Clock clock) {
        this.dsl = dsl;
        this.templates = templates;
        this.processes = processes;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    void addProcesses() {
        // Without a tenant the organizations are hidden (row-level security); organization_ids() lists them all.
        List<Long> organizations = dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
        int added = 0;
        for (long organization : organizations) {
            added += TenantContext.callWithTenant(organization, () -> isDemo() ? addToDemo() : 0);
        }
        if (added > 0) {
            LOG.info("Added {} demo process templates and processes.", added);
        }
    }

    private boolean isDemo() {
        return dsl.fetchExists(ORGANIZATION, ORGANIZATION.NAME.eq(ORGANIZATION_NAME));
    }

    /** Adds what is missing in the current organization; returns how many templates and processes. */
    int addToDemo() {
        int added = changeMoveOutTemplate();
        Long manager = manager();
        Long property = dsl.select(PROPERTY.ID).from(PROPERTY).where(PROPERTY.NAME.eq(PROPERTY_NAME))
                .fetchOne(PROPERTY.ID);
        if (manager == null || property == null) {
            return added;
        }
        Long lease = dsl.select(LEASE.ID).from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID)).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(property), UNIT.NAME.eq(UNIT_NAME), LEASE.END_DATE.isNotNull(),
                        LEASE.ACTIVATED_AT.isNotNull())
                .orderBy(LEASE.START_DATE.desc()).limit(1).fetchOne(LEASE.ID);
        if (lease != null && !dsl.fetchExists(PROCESS, PROCESS.TEMPLATE_CODE.eq(MOVE_OUT),
                PROCESS.LEASE_ID.eq(lease))) {
            added += start(MOVE_OUT, new ObjectRef("LEASE", lease), null, manager);
        }
        if (!dsl.fetchExists(PROCESS, PROCESS.TEMPLATE_CODE.eq(ANNUAL_INSPECTION),
                PROCESS.PROPERTY_ID.eq(property))) {
            added += start(ANNUAL_INSPECTION, new ObjectRef("PROPERTY", property),
                    LocalDate.now(clock).plusWeeks(3), manager);
        }
        return added;
    }

    /** The own copy of the move-out template with "Check smoke detectors" as its last step; 1 if made. */
    int changeMoveOutTemplate() {
        ProcessTemplate template = templates.get(MOVE_OUT);
        if (template.changed()) {
            return 0;
        }
        List<StepDefinition> steps = new ArrayList<>(template.steps());
        steps.add(new StepDefinition(
                Map.of("de", "Rauchmelder prüfen", "en", "Check smoke detectors"),
                Map.of("de", "Bei der Abnahme die Rauchmelder der Wohnung auslösen und das Ergebnis im Protokoll "
                                + "vermerken.",
                        "en", "Test the smoke detectors of the apartment at the handover and note the result in the "
                                + "protocol."),
                0, false, false, false, "RESPONSIBLE", null, null));
        templates.save(MOVE_OUT, null, new TemplateData(template.objectType(), template.reference(),
                template.name("de"), template.description().get("de"), steps, "de"));
        return 1;
    }

    /** Starts the template and completes its first step; 1 if started. */
    private int start(String templateCode, ObjectRef object, LocalDate referenceDate, long userId) {
        try {
            ProcessView process = processes.start(templateCode, object, referenceDate, userId, List.of());
            process.steps().stream().filter(StepView::open).min(Comparator.comparingInt(StepView::position))
                    .ifPresent(step -> processes.complete(process.id(), step.id(), userId));
            return 1;
        } catch (RuntimeException e) {
            // Demo data must never stop the start.
            LOG.warn("Demo process {} not started: {}", templateCode, e.getClass().getSimpleName());
            return 0;
        }
    }

    /** A manager of the organization, who starts the demo processes. */
    private Long manager() {
        return dsl.select(APP_USER.ID).from(APP_USER).join(USER_ROLE).on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(USER_ROLE.ROLE.eq("MANAGER")).orderBy(APP_USER.ID).limit(1).fetchOne(APP_USER.ID);
    }
}
