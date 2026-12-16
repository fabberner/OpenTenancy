package org.opentenancy.processes;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Starts the scheduled processes every night (requirement 062, decision 185), each schedule by itself. */
@Component
class ProcessScheduleJob implements NightlyJob {

    private final ProcessService service;
    private final String cron;

    ProcessScheduleJob(ProcessService service, @Value("${app.processes.cron:0 30 3 * * *}") String cron) {
        this.service = service;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "process-schedules";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.PROCESSES;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.each(service.dueScheduleIds(), service::startScheduled);
    }
}
