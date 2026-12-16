package org.opentenancy.condominium;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.BudgetStatus;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the task job reads of the budgets (requirement 215, decision 105): communities whose active budget does not
 * continue, so that no house money is charged from the next year on. Requires the tenant to be bound.
 */
@Component
public class BudgetDeadlineQuery {

    private final CondominiumRepository communities;

    BudgetDeadlineQuery(CondominiumRepository communities) {
        this.communities = communities;
    }

    /** The budget of {@code year} is missing for the community (communities have no personal data in the name). */
    public record MissingBudget(long communityId, String communityName, long propertyId, int year) {
    }

    /**
     * Per community of a property that is not archived: if its active budget does not continue and the management
     * does not end before 1 January of the following year, the budget of that year is missing. Communities without
     * an active budget never charged house money and are left out.
     */
    @Transactional(readOnly = true)
    public List<MissingBudget> missingBudgets() {
        List<MissingBudget> result = new ArrayList<>();
        for (Community community : communities.communities()) {
            if (community.propertyArchived()) {
                continue;
            }
            communities.budgets(community.id()).stream()
                    .filter(b -> b.status() == BudgetStatus.ACTIVE && !b.continues())
                    .findFirst()
                    .filter(b -> managedInto(community, b.year() + 1))
                    .map(Budget::year)
                    .ifPresent(year -> result.add(new MissingBudget(community.id(), community.name(),
                            community.propertyId(), year + 1)));
        }
        return result;
    }

    private static boolean managedInto(Community community, int year) {
        return community.managementEnd() == null || !community.managementEnd().isBefore(LocalDate.of(year, 1, 1));
    }
}
