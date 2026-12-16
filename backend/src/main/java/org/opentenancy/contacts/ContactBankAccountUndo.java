package org.opentenancy.contacts;

import org.opentenancy.contacts.ContactApi.BankAccountRequest;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a contact's bank account (requirement 132), through {@link ContactService#updateBankAccount}.
 * The IBAN is masked in the audit log (last four digits) and cannot be set back.
 */
@Component
class ContactBankAccountUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("bic", "account_holder");

    private final ContactService service;
    private final BankAccountRepository accounts;

    ContactBankAccountUndo(ContactService service, BankAccountRepository accounts) {
        this.service = service;
        this.accounts = accounts;
    }

    @Override
    public String table() {
        return "bank_account";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        long contactId = accounts.contactOf(recordId).orElseThrow(ContactService::notFound);
        BankAccount current = accounts.find(contactId, recordId).orElseThrow(ContactService::notFound);
        service.updateBankAccount(contactId, recordId, current.version(), new BankAccountRequest(current.iban(),
                v.text("bic", current.bic()), v.text("account_holder", current.accountHolder()), current.version()));
    }
}
