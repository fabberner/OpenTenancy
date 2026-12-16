package org.opentenancy.shared.jobs;

import static org.opentenancy.jooq.Tables.JOB_STATE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Until when the nightly jobs of an organization are done (table {@code job_state}, requirement 208). */
@Repository
class JobStateRepository {

    /** {@code doneUntil} moves only with a complete run; {@code failures} counts the failed ones since. */
    record State(Instant doneUntil, int failures, Instant nextAttemptAt) {
    }

    private final DSLContext dsl;

    JobStateRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Transactional(readOnly = true)
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    // The rest requires the organization to be bound.

    @Transactional(readOnly = true)
    Map<String, State> states() {
        return dsl.selectFrom(JOB_STATE).fetchMap(JOB_STATE.JOB, r -> new State(r.getDoneUntil().toInstant(),
                r.getFailures(), r.getNextAttemptAt() == null ? null : r.getNextAttemptAt().toInstant()));
    }

    @Transactional(readOnly = true)
    Instant organizationCreated() {
        return dsl.select(ORGANIZATION.CREATED_AT).from(ORGANIZATION).fetchSingle(ORGANIZATION.CREATED_AT)
                .toInstant();
    }

    @Transactional
    void save(String job, State state) {
        OffsetDateTime doneUntil = state.doneUntil().atOffset(ZoneOffset.UTC);
        OffsetDateTime next = state.nextAttemptAt() == null ? null : state.nextAttemptAt().atOffset(ZoneOffset.UTC);
        dsl.insertInto(JOB_STATE)
                .set(JOB_STATE.JOB, job)
                .set(JOB_STATE.DONE_UNTIL, doneUntil)
                .set(JOB_STATE.FAILURES, state.failures())
                .set(JOB_STATE.NEXT_ATTEMPT_AT, next)
                .onConflict(JOB_STATE.TENANT_ID, JOB_STATE.JOB).doUpdate()
                .set(JOB_STATE.DONE_UNTIL, doneUntil)
                .set(JOB_STATE.FAILURES, state.failures())
                .set(JOB_STATE.NEXT_ATTEMPT_AT, next)
                .set(JOB_STATE.VERSION, JOB_STATE.VERSION.plus(1))
                .execute();
    }
}
