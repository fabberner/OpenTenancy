package org.opentenancy.condominium;

import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.CommunityData;
import org.opentenancy.condominium.CondominiumRepository.VotingPrinciple;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Undo of a change of an owners' association's data (requirement 132), through {@link CondominiumService#update}. */
@Component
class CommunityUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("name", "total_shares", "voting_principle",
            "management_start", "management_end", "sale_consent_required");

    private final CondominiumService service;

    CommunityUndo(CondominiumService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "community";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        Community c = service.get(recordId);
        service.update(recordId, c.version(), new CommunityData(v.text("name", c.name()),
                v.decimal("total_shares", c.totalShares()),
                v.enumValue("voting_principle", VotingPrinciple.class, c.votingPrinciple()),
                v.date("management_start", c.managementStart()), v.date("management_end", c.managementEnd()),
                v.bool("sale_consent_required", c.saleConsentRequired())));
    }
}
