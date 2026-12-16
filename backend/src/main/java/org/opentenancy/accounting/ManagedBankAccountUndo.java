package org.opentenancy.accounting;

import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.ConcurrentModificationException;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a managed bank account (requirement 132): name and BIC. The IBAN is masked in the audit log
 * and the CSV mapping is not logged, so neither can be set back.
 */
@Component
class ManagedBankAccountUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("name", "bic");

    private final ManagedBankAccountRepository accounts;

    ManagedBankAccountUndo(ManagedBankAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public String table() {
        return "managed_bank_account";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        ManagedBankAccount a = accounts.find(recordId).orElseThrow(BankAccountController::notFound);
        if (!accounts.update(recordId, a.version(), v.text("name", a.name()), a.iban(), v.text("bic", a.bic()),
                a.csvMapping())) {
            throw new ConcurrentModificationException();
        }
    }
}
