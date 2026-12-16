package org.opentenancy.communication;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Every morning (requirement 185, decision 534): reminders after 7 days, expiry after 14 days. */
@Component
class ConfirmationJob implements NightlyJob {

    private final ConfirmationService service;
    private final String cron;

    ConfirmationJob(ConfirmationService service, @Value("${app.confirmations.cron:0 15 7 * * *}") String cron) {
        this.service = service;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "confirmation-reminders";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.CONFIRMATIONS;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.of(service.remindAndExpire());
    }
}
