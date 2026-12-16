package org.opentenancy.paperless;

import java.util.Map;

import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Looks for new documents in the Paperless-ngx inbox of every connected organization every five minutes (requirement
 * 164, decisions 425 and 430) and notifies the users of the inbox once per fetch.
 */
@Component
class PaperlessInboxJob {

    private static final Logger LOG = LoggerFactory.getLogger(PaperlessInboxJob.class);

    private final PaperlessInboxService inbox;
    private final PaperlessInboxRepository repository;
    private final NotificationService notifications;
    private final StaffDirectory staff;

    PaperlessInboxJob(PaperlessInboxService inbox, PaperlessInboxRepository repository,
            NotificationService notifications, StaffDirectory staff) {
        this.inbox = inbox;
        this.repository = repository;
        this.notifications = notifications;
        this.staff = staff;
    }

    @Scheduled(cron = "${app.paperless.inbox-cron:0 */5 * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "paperless-inbox")
    void scheduled() {
        LogContext.job("paperless-inbox", this::run);
    }

    /** Polls every connected organization with its tenant bound; returns the number of notifications written. */
    int run() {
        int written = 0;
        for (long organizationId : repository.organizationIds()) {
            try {
                written += TenantContext.callWithTenant(organizationId, this::poll);
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Paperless inbox fetch failed for organization {}", organizationId, e);
            }
        }
        return written;
    }

    private int poll() {
        PaperlessInboxService.NewDocuments arrived = inbox.poll();
        if (arrived.count() == 0) {
            return 0;
        }
        return notifications.notify(NotificationKind.DOCUMENT_INBOX_NEW, arrived.newest(),
                Map.of("number", String.valueOf(arrived.count())), staff.activeWith(Permission.DOCUMENT_INBOX));
    }
}
