package org.opentenancy.accounting;

import java.util.Map;
import java.util.TreeMap;

import org.opentenancy.accounting.DunningService.Proposal;
import org.opentenancy.accounting.DunningService.ProposalRun;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Creates or updates the dunning drafts every night after the charges (requirement 009, ADR-007), each debtor by
 * itself.
 */
@Component
class DunningJob implements NightlyJob {

    private final DunningService dunning;
    private final String cron;

    DunningJob(DunningService dunning, @Value("${app.dunning.cron:0 30 2 * * *}") String cron) {
        this.dunning = dunning;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "dunning-proposals";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.DUNNING;
    }

    @Override
    public Outcome run(Due due) {
        ProposalRun run = dunning.prepareProposals();
        Map<Long, Integer> newArrears = new TreeMap<>();
        Outcome outcome = Outcome.each(run.debtors(), Debtor::leaseId, debtor -> {
            Proposal proposal = dunning.propose(run, debtor);
            if (proposal.newArrearsOf() != null) {
                newArrears.merge(proposal.newArrearsOf(), 1, Integer::sum);
            }
            return proposal.drafts();
        });
        dunning.notifyArrears(newArrears, run.today());
        return outcome;
    }
}
