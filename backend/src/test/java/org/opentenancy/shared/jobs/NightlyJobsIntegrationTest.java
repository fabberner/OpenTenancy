package org.opentenancy.shared.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.JOB_STATE;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.time.TimeConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Nightly jobs make up for missed runs, try failed ones again and tell the administrators (requirement 208). */
@IntegrationTest
class NightlyJobsIntegrationTest {

    /** 02:00 in Berlin every night; the evening before is the start of every test. */
    private static final String CRON = "0 0 2 * * *";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private JobStateRepository states;

    @Autowired
    private OperatingProblems problems;

    private long tenant;
    private TestUser admin;
    private TestUser manager;
    /** Starts two days ahead at 20:00, so that the organization exists already. */
    private Instant now;
    private String jobName;
    private final List<List<LocalDate>> runs = new ArrayList<>();

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Jobs " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        jobName = "test-" + UUID.randomUUID().toString().substring(0, 8);
        now = today().plusDays(2).atTime(20, 0).atZone(TimeConfig.BUSINESS_ZONE).toInstant();
    }

    @Test
    void aMissedRunIsMadeUpForOnce() {
        NightlyJobs jobs = jobs(due -> NightlyJob.Outcome.of(1));

        // Seen for the first time: what was due within the last day.
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).containsExactly(List.of(today().plusDays(2)));
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(1);

        // Off for three nights: one run that knows all missed days.
        now = now.plus(Duration.ofDays(3));
        jobs.runDue((name, work) -> work.run());
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(2);
        assertThat(runs.getLast()).containsExactly(today().plusDays(3), today().plusDays(4), today().plusDays(5));
    }

    @Test
    void aRunOfAnotherInstanceIsNotRepeated() {
        NightlyJobs jobs = jobs(due -> NightlyJob.Outcome.of(1));
        // The other instance finishes between looking for due jobs and getting the lock.
        jobs.runDue((name, work) -> {
            work.run();
            work.run();
        });
        assertThat(runs).hasSize(1);
        // No lock: the job stays due.
        now = now.plus(Duration.ofDays(1));
        jobs.runDue((name, work) -> {
        });
        assertThat(runs).hasSize(1);
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(2);
    }

    @Test
    void repeatedFailuresAreShownToAdministratorsUntilTheJobSucceeds() {
        boolean[] broken = {true};
        NightlyJobs jobs = jobs(due -> {
            if (broken[0]) {
                throw new IllegalStateException("broken");
            }
            return NightlyJob.Outcome.of(1);
        });

        // The first failure may pass: tried again after ten minutes, nobody is told.
        jobs.runDue((name, work) -> work.run());
        assertThat(openProblems()).isZero();
        now = now.plus(Duration.ofMinutes(5));
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(1);
        now = now.plus(Duration.ofMinutes(5));
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(2);
        assertThat(openProblems()).isEqualTo(1);
        assertThat(get(admin)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(1);
            json.assertThat().extractingPath("$[0].problem").isEqualTo("CHARGES");
            json.assertThat().extractingPath("$[0].failed").isEqualTo(0);
        });
        assertThat(get(manager)).hasStatus(HttpStatus.FORBIDDEN);

        // Still failing: one notification for the administrators only.
        now = now.plus(Duration.ofHours(1));
        jobs.runDue((name, work) -> work.run());
        assertThat(runs).hasSize(3);
        assertThat(database.asOwner().select(NOTIFICATION.USER_ID).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(tenant), NOTIFICATION.KIND.eq("OPERATING_PROBLEM"))
                .fetch(NOTIFICATION.USER_ID)).containsExactly(admin.userId());

        broken[0] = false;
        now = now.plus(Duration.ofHours(4));
        jobs.runDue((name, work) -> work.run());
        assertThat(openProblems()).isZero();
        assertThat(get(admin)).bodyJson().extractingPath("$.length()").isEqualTo(0);
        assertThat(database.asOwner().select(JOB_STATE.FAILURES).from(JOB_STATE)
                .where(JOB_STATE.TENANT_ID.eq(tenant), JOB_STATE.JOB.eq(jobName)).fetchSingle(JOB_STATE.FAILURES))
                .isZero();
    }

    @Test
    void oneFaultyRecordDoesNotStopTheOthers() {
        List<Long> done = new ArrayList<>();
        NightlyJobs jobs = jobs(due -> NightlyJob.Outcome.each(List.of(1L, 2L, 3L), id -> {
            if (id == 2L) {
                throw new IllegalStateException("faulty");
            }
            done.add(id);
            return 1;
        }));
        jobs.runDue((name, work) -> work.run());
        now = now.plus(Duration.ofMinutes(10));
        jobs.runDue((name, work) -> work.run());

        assertThat(done).containsExactly(1L, 3L, 1L, 3L);
        assertThat(get(admin)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].failed").isEqualTo(1);
            json.assertThat().extractingPath("$[0].recordId").isEqualTo(2);
        });
    }

    private static LocalDate today() {
        return LocalDate.now(TimeConfig.BUSINESS_ZONE);
    }

    private int openProblems() {
        return database.asOwner().fetchCount(OPERATING_PROBLEM, OPERATING_PROBLEM.TENANT_ID.eq(tenant));
    }

    private MvcTestResult get(TestUser user) {
        return mvc.get().uri("/api/v1/operating-problems")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject())).exchange();
    }

    /** A runner with one job that works in the organization of the test only. */
    private NightlyJobs jobs(Function<NightlyJob.Due, NightlyJob.Outcome> work) {
        NightlyJob job = new NightlyJob() {
            @Override
            public String name() {
                return jobName;
            }

            @Override
            public String cron() {
                return CRON;
            }

            @Override
            public OperatingProblem problem() {
                return OperatingProblem.CHARGES;
            }

            @Override
            public Outcome run(Due due) {
                if (TenantContext.currentTenant().orElseThrow() != tenant) {
                    return Outcome.of(0);
                }
                runs.add(due.days());
                return work.apply(due);
            }
        };
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return TimeConfig.BUSINESS_ZONE;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        return new NightlyJobs(List.of(job), states, problems, clock);
    }
}
