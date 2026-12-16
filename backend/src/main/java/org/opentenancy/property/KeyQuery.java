package org.opentenancy.property;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What the portal reads of the key register (requirement 176, decision 481). Requires the tenant to be bound. */
@Component
public class KeyQuery {

    private final KeyRepository keys;

    KeyQuery(KeyRepository keys) {
        this.keys = keys;
    }

    /** A key issued to a lease, without other holders' data. */
    public record LeaseKey(String keyTypeName, String kind, String number, LocalDate issuedOn) {
    }

    @Transactional(readOnly = true)
    public List<LeaseKey> ofLease(long leaseId) {
        return keys.heldByLease(leaseId).stream()
                .map(k -> new LeaseKey(k.keyTypeName(), k.kind().name(), k.number(), k.issuedOn())).toList();
    }
}
