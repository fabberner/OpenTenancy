package org.opentenancy.notifications;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.jobs.NightlyJob.Due;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.stereotype.Component;

/** Lets tests of other packages run the daily occasions of one organization (requirement 144). */
@Component
public class NotificationTestSupport {

    private final DailyOccasions occasions;

    NotificationTestSupport(DailyOccasions occasions) {
        this.occasions = occasions;
    }

    public int runDaily(long organizationId, LocalDate today) {
        return TenantContext.callWithTenant(organizationId,
                () -> occasions.run(new Due(List.of(today), Instant.now())).done());
    }
}
