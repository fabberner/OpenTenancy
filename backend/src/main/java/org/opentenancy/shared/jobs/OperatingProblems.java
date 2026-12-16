package org.opentenancy.shared.jobs;

import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The open technical problems of an organization (requirement 208, decision 589): at most one per kind. A new one
 * publishes {@link OperatingProblemStarted}; solving it deletes the row. Requires the organization to be bound.
 */
@Component
public class OperatingProblems {

    /** An open problem; record and count only when single records failed. */
    record Open(OperatingProblem problem, Instant since, int failed, Long recordId) {
    }

    private final DSLContext dsl;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    OperatingProblems(DSLContext dsl, ApplicationEventPublisher events, Clock clock) {
        this.dsl = dsl;
        this.events = events;
        this.clock = clock;
    }

    /** Opens the problem, or brings the open one up to date without telling anybody again. */
    @Transactional
    public void report(OperatingProblem problem, int failed, Long recordId) {
        open(problem, failed, recordId).ifPresent(
                id -> events.publishEvent(new OperatingProblemStarted(id, problem)));
    }

    /** Opens the problem on the overview only, because the caller tells the administrators itself. */
    @Transactional
    public void show(OperatingProblem problem) {
        open(problem, 0, null);
    }

    /** The id of the problem if it is new. */
    private Optional<Long> open(OperatingProblem problem, int failed, Long recordId) {
        int updated = dsl.update(OPERATING_PROBLEM)
                .set(OPERATING_PROBLEM.FAILED, failed)
                .set(OPERATING_PROBLEM.RECORD_ID, recordId)
                .set(OPERATING_PROBLEM.VERSION, OPERATING_PROBLEM.VERSION.plus(1))
                .where(OPERATING_PROBLEM.CODE.eq(problem.name())).execute();
        if (updated > 0) {
            return Optional.empty();
        }
        return dsl.insertInto(OPERATING_PROBLEM)
                .set(OPERATING_PROBLEM.CODE, problem.name())
                .set(OPERATING_PROBLEM.SINCE, clock.instant().atOffset(ZoneOffset.UTC))
                .set(OPERATING_PROBLEM.FAILED, failed)
                .set(OPERATING_PROBLEM.RECORD_ID, recordId)
                .onConflict(OPERATING_PROBLEM.TENANT_ID, OPERATING_PROBLEM.CODE).doNothing()
                .returning(OPERATING_PROBLEM.ID).fetchOptional(OPERATING_PROBLEM.ID);
    }

    /** Closes the problem if it is open. */
    @Transactional
    public void solve(OperatingProblem problem) {
        dsl.deleteFrom(OPERATING_PROBLEM).where(OPERATING_PROBLEM.CODE.eq(problem.name())).execute();
    }

    @Transactional(readOnly = true)
    List<Open> open() {
        return dsl.selectFrom(OPERATING_PROBLEM).orderBy(OPERATING_PROBLEM.SINCE, OPERATING_PROBLEM.ID)
                .fetch(r -> new Open(OperatingProblem.valueOf(r.getCode()), r.getSince().toInstant(), r.getFailed(),
                        r.getRecordId()));
    }
}
