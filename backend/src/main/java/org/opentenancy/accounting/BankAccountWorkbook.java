package org.opentenancy.accounting;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.opentenancy.accounting.BankAccountController.ManagedBankAccountRequest;
import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.importing.Validated;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

/**
 * Bank accounts from the property workbook (requirement 156): a new account of the organization serving the property,
 * or – with an IBAN the organization knows – the existing account, which then also serves the property.
 */
@Component
public class BankAccountWorkbook {

    private final ManagedBankAccountRepository accounts;
    private final Validator validator;

    BankAccountWorkbook(ManagedBankAccountRepository accounts, Validator validator) {
        this.accounts = accounts;
        this.validator = validator;
    }

    /** Returns the id of the account, and whether it was created. */
    public long serve(long propertyId, String name, String iban, String bic) {
        ManagedBankAccountRequest request = Validated.check(validator, new ManagedBankAccountRequest(
                name == null || name.isBlank() ? iban : name.strip(), iban, blankToNull(bic), null,
                List.of(propertyId), null));
        String normalized = Iban.normalize(request.iban());
        for (ManagedBankAccount account : accounts.findAll()) {
            if (account.iban().equals(normalized)) {
                Set<Long> properties = new LinkedHashSet<>(accounts.propertyIds(account.id()));
                // Without properties the account serves all of them already; a list would narrow it to this one.
                if (!properties.isEmpty() && properties.add(propertyId)) {
                    accounts.replaceProperties(account.id(), properties);
                }
                return account.id();
            }
        }
        long id = accounts.insert(request.name().strip(), normalized, request.bic(), null);
        accounts.replaceProperties(id, List.of(propertyId));
        return id;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip().toUpperCase();
    }
}
