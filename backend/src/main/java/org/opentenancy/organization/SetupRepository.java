package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.ORGANIZATION_SETUP;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * The state of the setup assistant of the own organization (requirement 154); one row per organization, created with
 * the first step. Row-level security restricts it to the bound tenant.
 */
@Repository
class SetupRepository {

    /** Done steps and when the setup was finished; an organization without a row has done nothing yet. */
    record SetupState(List<String> steps, Instant completedAt) {

        static final SetupState NEW = new SetupState(List.of(), null);

        boolean completed() {
            return completedAt != null;
        }
    }

    private final DSLContext dsl;

    SetupRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    SetupState find() {
        return dsl.select(ORGANIZATION_SETUP.STEPS, ORGANIZATION_SETUP.COMPLETED_AT).from(ORGANIZATION_SETUP)
                .fetchOptional(r -> new SetupState(List.of(r.value1()),
                        r.value2() == null ? null : r.value2().toInstant()))
                .orElse(SetupState.NEW);
    }

    /** Marks a step as done (once). */
    void markStep(String step) {
        dsl.insertInto(ORGANIZATION_SETUP).set(ORGANIZATION_SETUP.STEPS, new String[] {step})
                .onConflict(ORGANIZATION_SETUP.TENANT_ID).doUpdate()
                .set(ORGANIZATION_SETUP.STEPS, DSL.when(
                        DSL.val(step).eq(DSL.any(ORGANIZATION_SETUP.STEPS)), ORGANIZATION_SETUP.STEPS)
                        .otherwise(DSL.arrayAppend(ORGANIZATION_SETUP.STEPS, step)))
                .execute();
    }

    void complete(Instant at) {
        dsl.insertInto(ORGANIZATION_SETUP).set(ORGANIZATION_SETUP.COMPLETED_AT, at.atOffset(ZoneOffset.UTC))
                .onConflict(ORGANIZATION_SETUP.TENANT_ID).doUpdate()
                .set(ORGANIZATION_SETUP.COMPLETED_AT, at.atOffset(ZoneOffset.UTC))
                .execute();
    }

    Optional<Instant> completedAt() {
        return Optional.ofNullable(find().completedAt());
    }
}
