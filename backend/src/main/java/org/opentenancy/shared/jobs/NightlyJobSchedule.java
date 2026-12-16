package org.opentenancy.shared.jobs;

import java.time.Duration;
import java.time.Instant;

import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Looks every minute for due nightly jobs; each runs on one instance at a time (ADR-007, ADR-064). */
@Component
@ConditionalOnProperty(name = "app.jobs.enabled", havingValue = "true", matchIfMissing = true)
class NightlyJobSchedule {

    private static final Duration LOCK_AT_MOST = Duration.ofMinutes(30);

    private final NightlyJobs jobs;
    private final LockingTaskExecutor locks;

    NightlyJobSchedule(NightlyJobs jobs, LockProvider lockProvider) {
        this.jobs = jobs;
        this.locks = new DefaultLockingTaskExecutor(lockProvider);
    }

    @Scheduled(fixedDelayString = "${app.jobs.nightly-delay:PT1M}",
            initialDelayString = "${app.jobs.nightly-initial-delay:PT20S}")
    void run() {
        jobs.runDue((name, work) -> locks.executeWithLock(work,
                new LockConfiguration(Instant.now(), name, LOCK_AT_MOST, Duration.ZERO)));
    }
}
