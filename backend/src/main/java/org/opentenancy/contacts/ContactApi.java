package org.opentenancy.contacts;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.banking.ValidIban;
import org.opentenancy.shared.validation.EmailAddress;
import org.opentenancy.shared.validation.PersonName;
import org.opentenancy.shared.validation.Period;
import org.opentenancy.shared.validation.PhoneNumber;
import org.opentenancy.shared.validation.PhoneNumbers;
import org.opentenancy.shared.validation.ValidPeriod;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the contact API (requirement 003). */
final class ContactApi {

    private ContactApi() {
    }

    @RequiredNameForKind
    @Schema(description = "Person fields are ignored for companies, the company name for persons.")
    record ContactRequest(
            @NotNull ContactKind kind,
            Salutation salutation,
            @Size(max = 50) String academicTitle,
            @Size(max = 100) @PersonName String firstName,
            @Size(max = 100) @PersonName String lastName,
            @Size(max = 200) String companyName,
            @Email(regexp = EmailAddress.REGEXP) @Size(max = 200) String email,
            @Size(max = 30) @PhoneNumber String phoneLandline,
            @Size(max = 30) @PhoneNumber String phoneMobile,
            @Valid PersonalDetails personalDetails,
            @Size(max = 2000) String description,
            @Schema(description = "Service provider, e.g. a craftsman (requirement 045)") Boolean serviceProvider,
            @Schema(description = "Trades of a service provider, from the selection list TRADE (requirement 174)")
            @Size(max = 13) List<@NotBlank @Size(max = 50) String> trades,
            @Schema(description = "Emergency number of a service provider") @Size(max = 30) @PhoneNumber
            String emergencyPhone,
            @Schema(description = "Language of letters and emails: de or en; empty: the organization's")
            @Pattern(regexp = "de|en") String correspondenceLanguage,
            @Schema(description = "VAT identification number, e.g. DE123456789; recognizes e-invoices (requirement 182)")
            @Size(max = 20) @Pattern(regexp = "\\s*[A-Za-z]{2}[0-9A-Za-z+*. ]{2,22}\\s*") String vatId,
            @Schema(description = "Required for updates: version of the loaded contact") Integer version) {

        ContactRequest {
            academicTitle = strip(academicTitle);
            firstName = strip(firstName);
            lastName = strip(lastName);
            companyName = strip(companyName);
            email = strip(email);
            phoneLandline = PhoneNumbers.normalize(strip(phoneLandline));
            phoneMobile = PhoneNumbers.normalize(strip(phoneMobile));
            description = strip(description);
            trades = trades == null ? List.of() : trades.stream().map(String::strip).toList();
            emergencyPhone = PhoneNumbers.normalize(strip(emergencyPhone));
        }

        ContactData toData() {
            return new ContactData(kind, salutation, academicTitle, firstName, lastName, companyName, email,
                    phoneLandline, phoneMobile, personalDetails, description, Boolean.TRUE.equals(serviceProvider),
                    trades, emergencyPhone, correspondenceLanguage, vatId).forKind();
        }

        @Override
        public String toString() {
            return "ContactRequest[" + kind + ", redacted]";
        }
    }

    @ValidPeriod
    record AddressRequest(
            @NotNull AddressType type,
            @NotNull @Valid Address address,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(description = "Required for updates: version of the loaded address") Integer version)
            implements Period {
    }

    record BankAccountRequest(
            @NotBlank @ValidIban @Schema(description = "Spaces and lower case are allowed") String iban,
            @Pattern(regexp = "[A-Z]{6}[A-Z0-9]{2}([A-Z0-9]{3})?") String bic,
            @Size(max = 200) String accountHolder,
            @Schema(description = "Required for updates: version of the loaded bank account") Integer version) {

        BankAccountRequest {
            iban = Iban.normalize(iban);
            bic = bic == null || bic.isBlank() ? null : bic.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
            accountHolder = strip(accountHolder);
        }
    }

    record ContactSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) ContactKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String displayName,
            String email,
            @Schema(description = "Mobile number, otherwise landline") String phone,
            @Schema(description = "City of the current address") String city,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Types derived from the data (decision 133)")
            List<ContactType> types,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Number of pinned notes (requirement 125)")
            int pinnedNotes,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Trades of a service provider (requirement 174)")
            List<String> trades,
            @Schema(description = "Subject and start of the note pinned last, at most 150 characters; only with access "
                    + "to personal data (requirement 221)")
            String pinnedNote) {

        static ContactSummaryResponse of(ContactSummary s) {
            return new ContactSummaryResponse(s.id(), s.kind(), s.displayName(), s.email(), s.phone(), s.city(),
                    s.types(), s.pinnedNotes(), s.trades(), s.pinnedNote());
        }

        @Override
        public String toString() {
            return "ContactSummaryResponse[id=" + id + ", redacted]";
        }
    }

    record AddressResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) AddressType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) Address address,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static AddressResponse of(ContactAddress a) {
            return new AddressResponse(a.id(), a.type(), a.address(), a.validFrom(), a.validTo(), a.version());
        }
    }

    record BankAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Without spaces; only the last four "
                    + "characters without PERSONAL_DATA_READ and ACCOUNTING_WRITE") String iban,
            String bic,
            String accountHolder,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BankAccountResponse of(BankAccount b) {
            return of(b, true);
        }

        static BankAccountResponse of(BankAccount b, boolean complete) {
            return new BankAccountResponse(b.id(), Iban.shown(b.iban(), complete), complete ? b.bic() : null,
                    b.accountHolder(), b.version());
        }
    }

    record ContactResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) ContactKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String displayName,
            Salutation salutation,
            String academicTitle,
            String firstName,
            String lastName,
            String companyName,
            String email,
            String phoneLandline,
            String phoneMobile,
            @Schema(description = "Only for ADMIN and MANAGER and only for persons; otherwise null")
            PersonalDetails personalDetails,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean serviceProvider,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> trades,
            String emergencyPhone,
            @Schema(description = "de or en; empty: the organization's language") String correspondenceLanguage,
            @Schema(description = "VAT identification number (requirement 182)") String vatId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AddressResponse> addresses,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<BankAccountResponse> bankAccounts) {

        static ContactResponse of(ContactService.ContactDetails details, boolean withPersonalDetails,
                boolean withIbans) {
            Contact contact = details.contact();
            ContactData d = contact.data();
            PersonalDetails personal = withPersonalDetails && d.kind() == ContactKind.PERSON
                    ? d.personalDetails() : null;
            return new ContactResponse(contact.id(), d.kind(), contact.displayName(), d.salutation(),
                    d.academicTitle(), d.firstName(), d.lastName(), d.companyName(), d.email(), d.phoneLandline(),
                    d.phoneMobile(), personal, d.description(), d.serviceProvider(), d.trades(), d.emergencyPhone(),
                    d.correspondenceLanguage(), d.vatId(), contact.version(),
                    details.addresses().stream().map(AddressResponse::of).toList(),
                    details.bankAccounts().stream().map(b -> BankAccountResponse.of(b, withIbans)).toList());
        }

        @Override
        public String toString() {
            return "ContactResponse[id=" + id + ", redacted]";
        }
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
