package org.opentenancy.contacts;

import java.net.URI;
import java.util.List;

import org.opentenancy.contacts.ContactApi.AddressRequest;
import org.opentenancy.contacts.ContactApi.AddressResponse;
import org.opentenancy.contacts.ContactApi.BankAccountRequest;
import org.opentenancy.contacts.ContactApi.BankAccountResponse;
import org.opentenancy.contacts.ContactApi.ContactRequest;
import org.opentenancy.contacts.ContactApi.ContactResponse;
import org.opentenancy.contacts.ContactApi.ContactSummaryResponse;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Persons and companies with addresses and bank accounts (requirement 003, ADR-008). */
@RestController
@RequestMapping(ApiPaths.BASE + "/contacts")
@Tag(name = "Contacts")
class ContactController {

    private final ContactService service;

    ContactController(ContactService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "listContacts", summary = "Contacts of the organization; search in name, email, city")
    PageResponse<ContactSummaryResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) ContactKind kind,
            @Parameter(description = "Types derived from the data; several: any of them (requirement 045)")
            @RequestParam(required = false) List<ContactType> types,
            @Parameter(description = "Only service providers with this trade (requirement 174)")
            @RequestParam(required = false) String trade,
            UserAuthentication authentication) {
        return service.list(query, kind, types, trade, maySeePersonalDetails(authentication))
                .map(ContactSummaryResponse::of);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getContact",
            summary = "Contact with addresses and bank accounts; personal details only for ADMIN and MANAGER")
    ContactResponse get(@PathVariable long id, UserAuthentication authentication) {
        return ContactResponse.of(service.get(id), maySeePersonalDetails(authentication),
                authentication.user().seesIbans());
    }

    @PostMapping
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createContact", summary = "Create a person or company")
    ResponseEntity<ContactResponse> create(@Valid @RequestBody ContactRequest request,
            UserAuthentication authentication) {
        ContactResponse created = ContactResponse.of(service.create(request.toData()),
                maySeePersonalDetails(authentication),
                authentication.user().seesIbans());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/contacts/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateContact", summary = "Change a contact")
    ContactResponse update(@PathVariable long id, @Valid @RequestBody ContactRequest request,
            UserAuthentication authentication) {
        return ContactResponse.of(service.update(id, requireVersion(request.version()), request.toData()),
                maySeePersonalDetails(authentication),
                authentication.user().seesIbans());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteContact", summary = "Delete a contact with its addresses and bank accounts")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/addresses")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createContactAddress", summary = "Add an address (at most one current address)")
    ResponseEntity<AddressResponse> createAddress(@PathVariable long id, @Valid @RequestBody AddressRequest request) {
        AddressResponse created = AddressResponse.of(service.createAddress(id, request));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/contacts/" + id + "/addresses/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}/addresses/{addressId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateContactAddress", summary = "Change an address")
    AddressResponse updateAddress(@PathVariable long id, @PathVariable long addressId,
            @Valid @RequestBody AddressRequest request) {
        return AddressResponse.of(service.updateAddress(id, addressId, requireVersion(request.version()), request));
    }

    @DeleteMapping("/{id}/addresses/{addressId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteContactAddress", summary = "Delete an address")
    ResponseEntity<Void> deleteAddress(@PathVariable long id, @PathVariable long addressId,
            @RequestParam int version) {
        service.deleteAddress(id, addressId, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/bank-accounts")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createBankAccount", summary = "Add a bank account (IBAN checksum is checked)")
    ResponseEntity<BankAccountResponse> createBankAccount(@PathVariable long id,
            @Valid @RequestBody BankAccountRequest request) {
        BankAccountResponse created = BankAccountResponse.of(service.createBankAccount(id, request));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/contacts/" + id + "/bank-accounts/"
                + created.id())).body(created);
    }

    @PutMapping("/{id}/bank-accounts/{accountId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateBankAccount", summary = "Change a bank account")
    BankAccountResponse updateBankAccount(@PathVariable long id, @PathVariable long accountId,
            @Valid @RequestBody BankAccountRequest request) {
        return BankAccountResponse.of(service.updateBankAccount(id, accountId, requireVersion(request.version()),
                request));
    }

    @DeleteMapping("/{id}/bank-accounts/{accountId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteBankAccount", summary = "Delete a bank account")
    ResponseEntity<Void> deleteBankAccount(@PathVariable long id, @PathVariable long accountId,
            @RequestParam int version) {
        service.deleteBankAccount(id, accountId, version);
        return ResponseEntity.noContent().build();
    }

    /** Sensitive personal data only with that permission (decisions 10 and 71). */
    private static boolean maySeePersonalDetails(UserAuthentication authentication) {
        return authentication.user().has(Permission.PERSONAL_DATA_READ);
    }

    private static int requireVersion(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }
}
