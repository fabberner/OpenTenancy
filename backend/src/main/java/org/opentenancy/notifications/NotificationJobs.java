package org.opentenancy.notifications;

import java.time.Clock;
import java.util.function.ToIntFunction;

import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The jobs of the notifications (requirement 143): immediate emails every minute and the deletion of old
 * notifications at night (the daily summary is {@link NotificationSummaryJob}) – each per organization, one failing organization does not stop the others.
 */
@Component
class NotificationJobs {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationJobs.class);

    private final NotificationRepository notifications;
    private final NotificationMailer mailer;
    private final TransactionTemplate transactions;
    private final Clock clock;

    NotificationJobs(NotificationRepository notifications, NotificationMailer mailer, TransactionTemplate transactions,
            Clock clock) {
        this.notifications = notifications;
        this.mailer = mailer;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.notifications.email-cron:0 * * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "notification-email")
    void immediate() {
        LogContext.job("notification-email", () -> {
            int sent = forEachOrganization(org -> mailer.sendImmediate(clock.instant()));
            if (sent > 0) {
                LOG.info("Notification emails: {} sent", sent);
            }
        });
    }

    @Scheduled(cron = "${app.notifications.cleanup-cron:0 40 3 * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "notification-cleanup")
    void cleanup() {
        LogContext.job("notification-cleanup", () -> LOG.info("Old notifications deleted: {}",
                forEachOrganization(org -> notifications.deleteOld(clock.instant()))));
    }

    int forEachOrganization(ToIntFunction<Long> work) {
        int total = 0;
        for (long organizationId : transactions.execute(status -> notifications.organizationIds())) {
            try {
                total += TenantContext.callWithTenant(organizationId,
                        () -> transactions.execute(status -> work.applyAsInt(organizationId)));
            } catch (RuntimeException e) {
                LOG.error("Notification job failed for organization {}", organizationId, e);
            }
        }
        return total;
    }
}
