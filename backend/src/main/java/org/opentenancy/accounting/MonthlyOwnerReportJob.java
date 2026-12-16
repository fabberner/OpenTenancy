package org.opentenancy.accounting;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.opentenancy.accounting.MonthlyOwnerReportService.Delivery;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.security.Permission;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * On the 5th of every month the owner reports of the previous month (requirement 186, decision 538), for organizations
 * that have them switched on. Months missed while the application was off are made up for.
 */
@Component
class MonthlyOwnerReportJob implements NightlyJob {

    private final MonthlyOwnerReportService service;
    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final String cron;

    MonthlyOwnerReportJob(MonthlyOwnerReportService service,
            NotificationService notifications, StaffDirectory staff,
            @Value("${app.owner-reports.cron:0 30 6 5 * *}") String cron) {
        this.service = service;
        this.notifications = notifications;
        this.staff = staff;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "owner-reports";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.OWNER_REPORTS;
    }

    @Override
    public Outcome run(Due due) {
        Outcome outcome = Outcome.of(0);
        if (!service.enabled()) {
            return outcome;
        }
        List<YearMonth> periods = due.days().stream().map(day -> YearMonth.from(day).minusMonths(1)).distinct()
                .toList();
        for (YearMonth period : periods) {
            AtomicInteger byPost = new AtomicInteger();
            outcome = outcome.plus(Outcome.each(service.ownersWithoutReport(period), owner -> {
                if (service.create(owner, period) == Delivery.NONE) {
                    byPost.incrementAndGet();
                }
                return 1;
            }));
            if (byPost.get() > 0) {
                // Neither portal nor email reaches these owners (requirement 211, decision 599).
                notifications.notify(NotificationKind.OWNER_REPORT_BY_POST,
                        period.getYear() * 100L + period.getMonthValue(),
                        Map.of("count", String.valueOf(byPost.get())),
                        staff.activeWith(Permission.MASTER_DATA_WRITE));
            }
        }
        return outcome;
    }
}
