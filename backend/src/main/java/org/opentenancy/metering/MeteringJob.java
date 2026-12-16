package org.opentenancy.metering;

import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.opentenancy.metering.ConsumptionInformationService.Channel;
import org.opentenancy.metering.MeteringRepository.Candidate;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.security.Permission;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Every night (requirement 183, decisions 522 and 525): fetches the consumption from the web services of the metering
 * companies, then creates the information of the previous month for every unit whose data arrived.
 */
@Component
class MeteringJob implements NightlyJob {

    private final MeteringAccessService accesses;
    private final ConsumptionInformationService information;
    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final String cron;

    MeteringJob(MeteringAccessService accesses, ConsumptionInformationService information,
            NotificationService notifications, StaffDirectory staff,
            @Value("${app.metering.cron:0 45 1 * * *}") String cron) {
        this.accesses = accesses;
        this.information = information;
        this.notifications = notifications;
        this.staff = staff;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "metering-consumption";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.CONSUMPTION;
    }

    @Override
    public Outcome run(Due due) {
        accesses.fetchAll();
        Outcome outcome = Outcome.of(0);
        for (YearMonth period : information.openPeriods()) {
            AtomicInteger byPost = new AtomicInteger();
            outcome = outcome.plus(Outcome.each(information.candidates(period), Candidate::leaseId, candidate -> {
                Channel channel = information.generate(candidate, period);
                if (channel == Channel.LETTER) {
                    byPost.incrementAndGet();
                }
                return channel == null ? 0 : 1;
            }));
            if (byPost.get() > 0) {
                // Neither portal nor email reaches these tenants (requirement 211, decision 599).
                notifications.notify(NotificationKind.CONSUMPTION_BY_POST,
                        period.getYear() * 100L + period.getMonthValue(),
                        Map.of("count", String.valueOf(byPost.get())),
                        staff.activeWith(Permission.MASTER_DATA_WRITE));
            }
        }
        return outcome;
    }
}
