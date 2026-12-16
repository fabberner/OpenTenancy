package org.opentenancy.condominium;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Charges the WEG house money every night (requirement 029, decision 105), each community by itself. */
@Component
class CondominiumJob implements NightlyJob {

    private final CondominiumService service;
    private final String cron;
    private final boolean generateOnStart;

    CondominiumJob(CondominiumService service, @Value("${app.condominium.cron:0 45 2 * * *}") String cron,
            @Value("${app.condominium.generate-on-start:false}") boolean generateOnStart) {
        this.service = service;
        this.cron = cron;
        this.generateOnStart = generateOnStart;
    }

    @Override
    public String name() {
        return "house-money";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.HOUSE_MONEY;
    }

    /** Local development: the demo data exists right after the start. */
    @Override
    public boolean onStart() {
        return generateOnStart;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.each(service.communityIds(), service::generate);
    }
}
