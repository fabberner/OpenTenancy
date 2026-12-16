package org.opentenancy.contacts;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

import org.opentenancy.contacts.ContactApi.AddressRequest;
import org.opentenancy.contacts.ContactApi.BankAccountRequest;
import org.opentenancy.documents.DocumentReferences;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Business rules for contacts, their addresses and bank accounts (requirement 003). */
@Service
@Transactional
class ContactService {

    private final ContactRepository contacts;
    private final ContactAddressRepository addresses;
    private final BankAccountRepository bankAccounts;
    private final DocumentReferences documents;

    private final Clock clock;

    ContactService(ContactRepository contacts, ContactAddressRepository addresses,
            BankAccountRepository bankAccounts, DocumentReferences documents, Clock clock) {
        this.clock = clock;
        this.contacts = contacts;
        this.addresses = addresses;
        this.bankAccounts = bankAccounts;
        this.documents = documents;
    }

    /** A contact with its addresses and bank accounts. */
    record ContactDetails(Contact contact, List<ContactAddress> addresses, List<BankAccount> bankAccounts) {
    }

    @Transactional(readOnly = true)
    PageResponse<ContactSummary> list(PageQuery query) {
        return contacts.list(query);
    }

    PageResponse<ContactSummary> list(PageQuery query, ContactKind kind) {
        return contacts.list(query, kind);
    }

    /** The contact list with kind and type filters (requirement 045). */
    PageResponse<ContactSummary> list(PageQuery query, ContactKind kind, List<ContactType> types, String trade,
            boolean withPinnedNote) {
        return contacts.list(new ContactRepository.Filter(kind, types, trade, LocalDate.now(clock), withPinnedNote),
                query);
    }

    @Transactional(readOnly = true)
    ContactDetails get(long id) {
        Contact contact = contacts.find(id).orElseThrow(ContactService::notFound);
        return new ContactDetails(contact, addresses.findByContact(id), bankAccounts.findByContact(id));
    }

    ContactDetails create(ContactData data) {
        return get(contacts.insert(data));
    }

    ContactDetails update(long id, int version, ContactData data) {
        requireExists(id);
        if (!data.serviceProvider() && contacts.hasServiceContracts(id)) {
            // Requirement 174: the provider of a service contract stays a service provider.
            throw new ConflictException(ProblemCodes.CONTACT_IS_CONTRACTOR,
                    "The contact is the service provider of a contract and stays a service provider.");
        }
        if (!contacts.update(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Deletes the contact with its addresses and bank accounts. Contacts referenced from other modules
     * (owners, later leases) cannot be deleted (decision 11): their foreign keys restrict the delete, so this
     * module does not need to know who references contacts.
     */
    void delete(long id, int version) {
        requireExists(id);
        if (documents.existForContact(id)) {
            throw new ConflictException(ProblemCodes.HAS_DOCUMENTS,
                    "A contact with documents cannot be deleted. Delete its documents first.");
        }
        boolean deleted;
        try {
            deleted = contacts.delete(id, version);
        } catch (DataIntegrityViolationException _) {
            throw new ConflictException(ProblemCodes.CONTACT_IN_USE,
                    "The contact is still in use, e.g. as an owner, and cannot be deleted.");
        }
        if (!deleted) {
            throw new ConcurrentModificationException();
        }
    }

    ContactAddress createAddress(long contactId, AddressRequest request) {
        requireExists(contactId);
        long id = oneCurrentAddress(() -> addresses.insert(contactId, request.type(), request.address(),
                request.validFrom(), request.validTo()));
        return addresses.find(contactId, id).orElseThrow();
    }

    ContactAddress updateAddress(long contactId, long addressId, int version, AddressRequest request) {
        requireExists(contactId);
        addresses.find(contactId, addressId).orElseThrow(ContactService::notFound);
        boolean updated = oneCurrentAddress(() -> addresses.update(contactId, addressId, version, request.type(),
                request.address(), request.validFrom(), request.validTo()));
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        return addresses.find(contactId, addressId).orElseThrow();
    }

    void deleteAddress(long contactId, long addressId, int version) {
        requireExists(contactId);
        addresses.find(contactId, addressId).orElseThrow(ContactService::notFound);
        if (!addresses.delete(contactId, addressId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    BankAccount createBankAccount(long contactId, BankAccountRequest request) {
        requireExists(contactId);
        long id = uniqueIban(() -> bankAccounts.insert(contactId, request.iban(), request.bic(),
                request.accountHolder()));
        return bankAccounts.find(contactId, id).orElseThrow();
    }

    BankAccount updateBankAccount(long contactId, long accountId, int version, BankAccountRequest request) {
        requireExists(contactId);
        bankAccounts.find(contactId, accountId).orElseThrow(ContactService::notFound);
        boolean updated = uniqueIban(() -> bankAccounts.update(contactId, accountId, version, request.iban(),
                request.bic(), request.accountHolder()));
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        return bankAccounts.find(contactId, accountId).orElseThrow();
    }

    void deleteBankAccount(long contactId, long accountId, int version) {
        requireExists(contactId);
        bankAccounts.find(contactId, accountId).orElseThrow(ContactService::notFound);
        if (!bankAccounts.delete(contactId, accountId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private void requireExists(long contactId) {
        contacts.find(contactId).orElseThrow(ContactService::notFound);
    }

    private static <T> T oneCurrentAddress(Supplier<T> change) {
        return translateDuplicate(change, "contact_address_one_current", "type", "OneCurrentAddress");
    }

    private static <T> T uniqueIban(Supplier<T> change) {
        return translateDuplicate(change, "bank_account_iban_unique", "iban", "Unique");
    }

    /** A unique constraint violation becomes a field error; the message contains no data values. */
    private static <T> T translateDuplicate(Supplier<T> change, String constraint, String field, String code) {
        try {
            return change.get();
        } catch (DuplicateKeyException e) {
            if (e.getMessage() != null && e.getMessage().contains(constraint)) {
                throw new FieldValidationException(field, code);
            }
            throw e;
        }
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
