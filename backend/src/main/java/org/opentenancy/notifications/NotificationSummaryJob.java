package org.opentenancy.notifications;

import java.time.Clock;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The daily summary of the notifications at 7:00 (requirement 143), also after the application was off then. */
@Component
class NotificationSummaryJob implements NightlyJob {

    private final NotificationMailer mailer;
    private final Clock clock;
    private final String cron;

    NotificationSummaryJob(NotificationMailer mailer, Clock clock,
            @Value("${app.notifications.digest-cron:0 0 7 * * *}") String cron) {
        this.mailer = mailer;
        this.clock = clock;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "notification-digest";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.SUMMARY;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.of(mailer.sendDigest(clock.instant(), due.since()));
    }
}
