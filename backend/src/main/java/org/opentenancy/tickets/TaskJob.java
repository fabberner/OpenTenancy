package org.opentenancy.tickets;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Creates and closes the generated tasks every night (requirement 017, decision 51, ADR-007). Idempotent: running it
 * again creates nothing new.
 */
@Component
class TaskJob implements NightlyJob {

    private final TaskService service;
    private final String cron;
    private final boolean generateOnStart;

    TaskJob(TaskService service, @Value("${app.tasks.cron:0 0 3 * * *}") String cron,
            @Value("${app.tasks.generate-on-start:false}") boolean generateOnStart) {
        this.service = service;
        this.cron = cron;
        this.generateOnStart = generateOnStart;
    }

    @Override
    public String name() {
        return "task-generation";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.TASKS;
    }

    /** Local development: the demo data exists right after the start. */
    @Override
    public boolean onStart() {
        return generateOnStart;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.of(service.generate());
    }
}
