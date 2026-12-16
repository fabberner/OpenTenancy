package org.opentenancy.contacts;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Set;

import org.opentenancy.contacts.ContactApi.AddressRequest;
import org.opentenancy.contacts.ContactApi.BankAccountRequest;
import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.Payloads;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.opentenancy.shared.validation.PersonName;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Change of contact data (requirement 061, decision 173): a new name (with an optional proof), a postal address
 * (owners) or forwarding address (tenants), or a new bank account. Each part is checked like in the contact form and
 * applied on approval; the old name stays in the audit log, an earlier current address becomes a previous one, an
 * existing bank account is kept. Phone, email and language stay direct changes in the profile (decision 94).
 *
 * <p>Data: {@code {"name": {"salutation": "MS", "academicTitle": null, "firstName": "…", "lastName": "…"},
 * "address": {"type": "FORWARDING", "street": "…", "houseNumber": "…", "zipCode": "…", "city": "…",
 * "countryCode": "DE", "validFrom": "2027-04-01"}, "bankAccount": {"iban": "…", "bic": null,
 * "accountHolder": "…"}} – at least one of name, address and bank account; attachments are proofs.
 */
@Component
class ContactChangeRequestHandler implements RequestTypeHandler {

    private final ContactService contacts;
    private final ContactAddressRepository addresses;
    private final BankAccountRepository bankAccounts;
    private final RequestAttachments attachments;
    private final Validator validator;
    private final Clock clock;

    ContactChangeRequestHandler(ContactService contacts, ContactAddressRepository addresses,
            BankAccountRepository bankAccounts, RequestAttachments attachments, Validator validator, Clock clock) {
        this.contacts = contacts;
        this.addresses = addresses;
        this.bankAccounts = bankAccounts;
        this.attachments = attachments;
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public RequestType type() {
        return RequestType.CONTACT_CHANGE;
    }

    @Override
    public boolean allowedFor(Requester requester) {
        return requester.tenant() || requester.owner();
    }

    @Override
    public JsonNode validate(Requester requester, RequestObject object, JsonNode payload) {
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        JsonNode name = payload == null ? null : payload.get("name");
        if (name != null && !name.isNull()) {
            stored.set("name", name(name));
        }
        JsonNode address = payload == null ? null : payload.get("address");
        if (address != null && !address.isNull()) {
            AddressRequest request = address(address);
            boolean allowed = request.type() == AddressType.CURRENT ? requester.owner()
                    : request.type() == AddressType.FORWARDING && requester.tenant();
            if (!allowed) {
                throw new FieldValidationException("payload.address.type", "AddressType");
            }
            stored.set("address", addressNode(request));
        }
        JsonNode bank = payload == null ? null : payload.get("bankAccount");
        if (bank != null && !bank.isNull()) {
            BankAccountRequest request = new BankAccountRequest(Payloads.text(bank, "iban", 40, true),
                    Payloads.text(bank, "bic", 11, false), Payloads.text(bank, "accountHolder", 200, false), null);
            check(request, "payload.bankAccount.");
            ObjectNode node = stored.putObject("bankAccount");
            node.put("iban", request.iban());
            node.put("bic", request.bic());
            node.put("accountHolder", request.accountHolder());
        }
        if (stored.isEmpty()) {
            throw new FieldValidationException("payload", "NothingToChange");
        }
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        long contactId = approval.contactId();
        JsonNode p = approval.payload();
        if (p.has("name")) {
            ContactService.ContactDetails current = contacts.get(contactId);
            ContactData d = current.contact().data();
            JsonNode n = p.get("name");
            ContactData changed = new ContactData(d.kind(),
                    n.hasNonNull("salutation") ? Salutation.valueOf(n.get("salutation").asString()) : d.salutation(),
                    n.hasNonNull("academicTitle") ? n.get("academicTitle").asString() : d.academicTitle(),
                    n.hasNonNull("firstName") ? n.get("firstName").asString() : d.firstName(),
                    n.hasNonNull("lastName") ? n.get("lastName").asString() : d.lastName(),
                    n.hasNonNull("companyName") ? n.get("companyName").asString() : d.companyName(),
                    d.email(), d.phoneLandline(), d.phoneMobile(), d.personalDetails(), d.description(),
                    d.serviceProvider(), d.trades(), d.emergencyPhone(), d.correspondenceLanguage(), d.vatId());
            contacts.update(contactId, current.contact().version(), changed);
        }
        if (p.has("address")) {
            AddressRequest request = address(p.get("address"));
            if (request.type() == AddressType.CURRENT) {
                // The earlier current address becomes a previous one, ending the day before.
                LocalDate from = request.validFrom() == null ? LocalDate.now(clock) : request.validFrom();
                for (ContactAddress old : addresses.findByContact(contactId)) {
                    if (old.type() == AddressType.CURRENT) {
                        contacts.updateAddress(contactId, old.id(), old.version(), new AddressRequest(
                                AddressType.PREVIOUS, old.address(), old.validFrom(), from.minusDays(1), null));
                    }
                }
            }
            contacts.createAddress(contactId, request);
        }
        if (p.has("bankAccount")) {
            JsonNode b = p.get("bankAccount");
            String iban = b.get("iban").asString();
            boolean known = bankAccounts.findByContact(contactId).stream().anyMatch(a -> a.iban().equals(iban));
            if (!known) {
                contacts.createBankAccount(contactId, new BankAccountRequest(iban,
                        b.hasNonNull("bic") ? b.get("bic").asString() : null,
                        b.hasNonNull("accountHolder") ? b.get("accountHolder").asString() : null, null));
            }
        }
        // Attachments are proofs, e.g. a marriage certificate; they move to the contact's documents.
        attachments.of(approval.requestId())
                .forEach(a -> attachments.moveToContact(approval.requestId(), a.id(), contactId));
        return new RequestResult("CONTACT", contactId);
    }

    private ObjectNode name(JsonNode name) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        String salutation = Payloads.choice(name, "salutation", java.util.Arrays.stream(Salutation.values())
                .map(Enum::name).toList(), false);
        String title = Payloads.text(name, "academicTitle", 50, false);
        String first = personName(name, "firstName");
        String last = personName(name, "lastName");
        String company = Payloads.text(name, "companyName", 200, false);
        if (first == null && last == null && company == null) {
            throw new FieldValidationException("payload.name", "NotBlank");
        }
        node.put("salutation", salutation);
        node.put("academicTitle", title);
        node.put("firstName", first);
        node.put("lastName", last);
        node.put("companyName", company);
        return node;
    }

    private static String personName(JsonNode name, String field) {
        String value = Payloads.text(name, field, 100, false);
        if (value != null && !value.matches(PersonName.REGEXP)) {
            throw new FieldValidationException("payload.name." + field, "PersonName");
        }
        return value;
    }

    private AddressRequest address(JsonNode node) {
        String type = Payloads.choice(node, "type", java.util.List.of("CURRENT", "FORWARDING"), true);
        Address address = new Address(Payloads.text(node, "street", 200, true),
                Payloads.text(node, "houseNumber", 20, true), Payloads.text(node, "addressSupplement", 200, false),
                Payloads.text(node, "zipCode", 20, true), Payloads.text(node, "city", 100, true),
                Payloads.text(node, "countryCode", 2, false));
        AddressRequest request = new AddressRequest(AddressType.valueOf(type), address,
                Payloads.date(node, "validFrom", false), null, null);
        check(address, "payload.address.");
        return request;
    }

    private static ObjectNode addressNode(AddressRequest request) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        Address a = request.address();
        node.put("type", request.type().name());
        node.put("street", a.street());
        node.put("houseNumber", a.houseNumber());
        node.put("addressSupplement", a.addressSupplement());
        node.put("zipCode", a.zipCode());
        node.put("city", a.city());
        node.put("countryCode", a.countryCode());
        node.put("validFrom", request.validFrom() == null ? null : request.validFrom().toString());
        return node;
    }

    private <T> void check(T value, String prefix) {
        Set<ConstraintViolation<T>> violations = validator.validate(value);
        if (!violations.isEmpty()) {
            ConstraintViolation<T> first = violations.iterator().next();
            String code = first.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
            throw new FieldValidationException(prefix + first.getPropertyPath(), code);
        }
    }
}
