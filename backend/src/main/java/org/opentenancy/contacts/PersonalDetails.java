package org.opentenancy.contacts;

import java.time.LocalDate;
import java.util.Locale;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.opentenancy.shared.validation.PlausibleBirthDate;

/**
 * Sensitive personal data of a person (domain model, decision 10): only for ADMIN and MANAGER,
 * never logged, never in lists. All values are optional.
 */
@Schema(description = "Sensitive; returned only to ADMIN and MANAGER")
public record PersonalDetails(
        @Past @PlausibleBirthDate LocalDate dateOfBirth,
        @Size(max = 100) String placeOfBirth,
        @Pattern(regexp = "[A-Z]{2}") @Schema(description = "ISO 3166-1 alpha-2") String nationality,
        @Pattern(regexp = "[A-Z0-9]{5,20}") @Schema(description = "Letters and digits; spaces are removed")
        String idCardNumber) {

    public PersonalDetails {
        placeOfBirth = strip(placeOfBirth);
        nationality = strip(nationality);
        idCardNumber = idCardNumber == null || idCardNumber.isBlank()
                ? null
                : idCardNumber.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    static final PersonalDetails NONE = new PersonalDetails(null, null, null, null);

    boolean isEmpty() {
        return dateOfBirth == null && placeOfBirth == null && nationality == null && idCardNumber == null;
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Never print personal data, e.g. in exception messages or logs. */
    @Override
    public String toString() {
        return "PersonalDetails[redacted]";
    }
}
