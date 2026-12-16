package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import org.opentenancy.tenancy.RentIncreaseRepository.Kind;
import org.opentenancy.tenancy.RentIncreaseRepository.Status;
import org.springframework.stereotype.Component;

/**
 * Consent to a comparative rent increase given by link (requirement 185, decision 531): what the tenants agree to and
 * recording the consent once all of them confirmed.
 */
@Component
public class RentIncreaseConsents {

    private final RentIncreaseRepository increases;
    private final RentIncreaseService service;

    RentIncreaseConsents(RentIncreaseRepository increases, RentIncreaseService service) {
        this.increases = increases;
        this.service = service;
    }

    /** A declared comparative rent increase waiting for consent. */
    public record AwaitingConsent(long id, long leaseId, BigDecimal newBaseRent, LocalDate effectiveDate,
            LocalDate consentDeadline) {
    }

    /** The increase of the lease if it is a declared comparative rent increase. */
    public Optional<AwaitingConsent> awaiting(long leaseId, long increaseId) {
        return increases.find(leaseId, increaseId)
                .filter(i -> i.kind() == Kind.COMPARATIVE_RENT && i.status() == Status.DECLARED)
                .map(i -> new AwaitingConsent(i.id(), i.leaseId(), i.newBaseRent(), i.effectiveDate(),
                        i.consentDeadline()));
    }

    /** Records the consent on the date; nothing happens when the increase no longer awaits it. */
    public void consent(long leaseId, long increaseId, LocalDate consentDate) {
        increases.find(leaseId, increaseId).filter(i -> i.status() == Status.DECLARED)
                .ifPresent(i -> service.consent(leaseId, increaseId, i.version(), consentDate));
    }
}
