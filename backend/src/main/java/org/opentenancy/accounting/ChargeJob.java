package org.opentenancy.accounting;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Generates the charges of the new month for all leases every night (requirement 007, ADR-007), each lease by itself.
 * Idempotent: running it again creates nothing new.
 */
@Component
class ChargeJob implements NightlyJob {

    private final ChargeService service;
    private final String cron;
    private final boolean generateOnStart;

    ChargeJob(ChargeService service, @Value("${app.charges.cron:0 0 2 * * *}") String cron,
            @Value("${app.charges.generate-on-start:false}") boolean generateOnStart) {
        this.service = service;
        this.cron = cron;
        this.generateOnStart = generateOnStart;
    }

    @Override
    public String name() {
        return "charge-generation";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.CHARGES;
    }

    /** Local development: the demo data exists right after the start. */
    @Override
    public boolean onStart() {
        return generateOnStart;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.each(service.activatedLeaseIds(), service::generate);
    }
}
