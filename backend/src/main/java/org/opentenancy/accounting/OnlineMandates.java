package org.opentenancy.accounting;

import java.time.LocalDate;
import java.util.Optional;

import org.opentenancy.accounting.DirectDebitRepository.Mandate;
import org.opentenancy.accounting.DirectDebitRepository.MandateData;
import org.opentenancy.accounting.DirectDebitRepository.MandateStatus;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.banking.Iban;
import org.springframework.stereotype.Component;

/**
 * The SEPA mandate given online by link (requirement 185, decision 535): a pending mandate of a lease is sent for
 * confirmation with its form; the confirmation with account holder and IBAN makes it active.
 */
@Component
public class OnlineMandates {

    private final DirectDebitService service;
    private final DirectDebitRepository directDebits;

    OnlineMandates(DirectDebitService service, DirectDebitRepository directDebits) {
        this.service = service;
        this.directDebits = directDebits;
    }

    /** A pending mandate of a lease. The holder name and IBAN are personal data. */
    public record PendingMandate(long id, long leaseId, String reference, String creditor, String debtorName,
            String iban) {

        @Override
        public String toString() {
            return "PendingMandate[id=" + id + ", redacted]";
        }
    }

    /** The mandate if it is a pending mandate of the lease. */
    public Optional<PendingMandate> pending(long leaseId, long mandateId) {
        return directDebits.mandate(mandateId)
                .filter(m -> m.debtor().isLease() && m.debtor().id() == leaseId
                        && m.status() == MandateStatus.PENDING)
                .map(m -> new PendingMandate(m.id(), leaseId, m.reference(), directDebits.organizationName(),
                        m.data().debtorName(), m.data().iban()));
    }

    /** The mandate form to confirm. */
    public byte[] form(long mandateId) {
        return service.mandateForm(mandateId);
    }

    /** Checks the account given online; returns the normalized IBAN. */
    public static String validIban(String iban) {
        if (iban == null || !Iban.isValid(iban)) {
            throw new FieldValidationException("iban", "Iban");
        }
        return Iban.normalize(iban);
    }

    /**
     * The debtor confirmed the mandate: holder and IBAN as given, signed on the confirmation date, the confirmed form
     * as its document. Nothing happens when the mandate is no longer pending.
     */
    public boolean sign(long mandateId, String accountHolder, String iban, LocalDate signedOn, long documentId) {
        Optional<Mandate> mandate = directDebits.mandate(mandateId).filter(m -> m.status() == MandateStatus.PENDING);
        if (mandate.isEmpty()) {
            return false;
        }
        Mandate m = mandate.get();
        String normalized = validIban(iban);
        boolean sameAccount = normalized.equals(Iban.normalize(m.data().iban()));
        service.updateMandate(mandateId, m.version(), new MandateData(accountHolder.strip(), normalized,
                sameAccount ? m.data().bic() : null, signedOn));
        directDebits.setMandateDocument(mandateId, documentId);
        return true;
    }
}
