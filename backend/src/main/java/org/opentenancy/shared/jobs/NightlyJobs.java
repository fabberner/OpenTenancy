package org.opentenancy.shared.jobs;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.opentenancy.shared.jobs.JobStateRepository.State;
import org.opentenancy.shared.jobs.NightlyJob.Due;
import org.opentenancy.shared.jobs.NightlyJob.Outcome;
import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Runs the nightly jobs per organization (requirement 208, ADR-064). A job is due when one of its times has passed
 * since its last complete run – at night as well as after the application was switched off or the computer slept. A
 * failed job is tried again after 10 minutes, an hour and then every four hours; from the second failure on the
 * administrators see it as {@link OperatingProblem}.
 */
@Component
public class NightlyJobs {

    private static final Logger LOG = LoggerFactory.getLogger(NightlyJobs.class);
    /** The first failure may be a passing one, e.g. a restart of the database. */
    private static final int REPORT_AFTER = 2;

    private final List<NightlyJob> jobs;
    private final JobStateRepository states;
    private final OperatingProblems problems;
    private final Clock clock;

    NightlyJobs(List<NightlyJob> jobs, JobStateRepository states, OperatingProblems problems, Clock clock) {
        this.jobs = jobs.stream().sorted(Comparator.comparing((NightlyJob j) -> NightlyPlan.timeOfDay(j.cron()))
                .thenComparing(NightlyJob::name)).toList();
        this.states = states;
        this.problems = problems;
        this.clock = clock;
    }

    /** Local development: the demo data reaches the current month right after the start. */
    @EventListener(ApplicationReadyEvent.class)
    void onStart() {
        jobs.stream().filter(NightlyJob::onStart).forEach(this::runNow);
    }

    /**
     * Runs the due jobs in the order of their times. {@code locked} runs the work of a job unless another instance
     * does; what is due is therefore read again inside.
     */
    void runDue(BiConsumer<String, Runnable> locked) {
        Map<NightlyJob, List<Long>> due = new LinkedHashMap<>();
        for (long organizationId : states.organizationIds()) {
            for (NightlyJob job : dueJobs(organizationId)) {
                due.computeIfAbsent(job, j -> new ArrayList<>()).add(organizationId);
            }
        }
        for (NightlyJob job : jobs) {
            if (due.containsKey(job)) {
                locked.accept(job.name(), () -> LogContext.job(job.name(),
                        () -> due.get(job).forEach(organizationId -> runDue(job, organizationId))));
            }
        }
    }

    /** Runs the job for every organization now, whatever its state; returns what was done. */
    public int runNow(NightlyJob job) {
        Instant now = clock.instant();
        Due today = new Due(List.of(LocalDate.now(clock)), now);
        int done = 0;
        for (long organizationId : states.organizationIds()) {
            done += attempt(job, organizationId, today).done();
        }
        LOG.info("Job {} done: {}", job.name(), done);
        return done;
    }

    private List<NightlyJob> dueJobs(long organizationId) {
        try {
            return TenantContext.callWithTenant(organizationId, () -> {
                Map<String, State> known = states.states();
                Instant now = clock.instant();
                List<NightlyJob> due = new ArrayList<>();
                for (NightlyJob job : jobs) {
                    State state = known.get(job.name());
                    if (state == null) {
                        state = new State(NightlyPlan.start(states.organizationCreated(), now), 0, null);
                        states.save(job.name(), state);
                    }
                    if (!missed(job, state, now).isEmpty()) {
                        due.add(job);
                    }
                }
                return due;
            });
        } catch (RuntimeException e) {
            // One organization must not stop the others; only the ID is logged.
            LOG.error("Reading the due jobs failed for organization {}", organizationId, e);
            return List.of();
        }
    }

    private static List<LocalDate> missed(NightlyJob job, State state, Instant now) {
        return state.nextAttemptAt() != null && state.nextAttemptAt().isAfter(now) ? List.of()
                : NightlyPlan.missed(job.cron(), state.doneUntil(), now);
    }

    private void runDue(NightlyJob job, long organizationId) {
        try {
            Instant now = clock.instant();
            State state = TenantContext.callWithTenant(organizationId, () -> states.states().get(job.name()));
            List<LocalDate> days = missed(job, state, now);
            if (days.isEmpty()) {
                return;
            }
            Outcome outcome = attempt(job, organizationId, new Due(days, state.doneUntil()));
            TenantContext.callWithTenant(organizationId, () -> {
                record(job, state, outcome, now);
                return null;
            });
        } catch (RuntimeException e) {
            LOG.error("Recording the job failed for organization {}", organizationId, e);
        }
    }

    private void record(NightlyJob job, State state, Outcome outcome, Instant now) {
        if (outcome.complete()) {
            states.save(job.name(), new State(now, 0, null));
            problems.solve(job.problem());
            return;
        }
        int failures = state.failures() + 1;
        states.save(job.name(), new State(state.doneUntil(), failures, NightlyPlan.retry(failures, now)));
        if (failures >= REPORT_AFTER) {
            problems.report(job.problem(), outcome.failed(), outcome.failedRecord());
        }
    }

    /** One organization must not stop the others: an exception becomes an aborted run. */
    private static Outcome attempt(NightlyJob job, long organizationId, Due due) {
        try {
            return TenantContext.callWithTenant(organizationId, () -> {
                Outcome outcome = job.run(due);
                if (outcome.done() > 0 || outcome.failed() > 0) {
                    LOG.info("Job {}: {} done, {} failed, {} days", job.name(), outcome.done(), outcome.failed(),
                            due.days().size());
                }
                return outcome;
            });
        } catch (RuntimeException e) {
            LOG.error("Job {} failed for organization {}", job.name(), organizationId, e);
            return Outcome.JOB_ABORTED;
        }
    }
}
