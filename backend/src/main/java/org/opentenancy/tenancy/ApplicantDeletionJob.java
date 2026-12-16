package org.opentenancy.tenancy;

import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deletes the data of applicants who were not selected every night (requirement 180, decision 505): six months after
 * the letting or withdrawal of the listing, 30 days after the applicant withdrew. Logs counts only.
 */
@Component
class ApplicantDeletionJob implements NightlyJob {

    private final ListingService service;
    private final String cron;

    ApplicantDeletionJob(ListingService service,
            @Value("${app.applicants.deletion-cron:0 30 3 * * *}") String cron) {
        this.service = service;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "applicant-deletion";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.APPLICANT_DELETION;
    }

    @Override
    public Outcome run(Due due) {
        return Outcome.each(service.applicantsDueForDeletion(), service::deleteDueApplicant);
    }
}
