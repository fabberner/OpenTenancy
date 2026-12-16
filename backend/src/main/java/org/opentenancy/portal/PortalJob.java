package org.opentenancy.portal;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deactivates portal accounts six months after the contact's last lease or ownership ended (decision 89), every
 * night.
 */
@Component
class PortalJob implements NightlyJob {

    private final PortalAccessService service;
    private final String cron;

    PortalJob(PortalAccessService service, @Value("${app.portal.cron:0 15 3 * * *}") String cron) {
        this.service = service;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "portal-deactivation";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.PORTAL_DEACTIVATION;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.of(service.deactivateInactive());
    }
}
