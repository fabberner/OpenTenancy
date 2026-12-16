package org.opentenancy.shared.address;

import org.opentenancy.shared.validation.HouseNumber;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Postal address, embedded in properties, buildings and contact addresses. The country defaults to
 * Germany; German postal codes must have five digits (domain model, decision 14).
 */
@ValidZipCode
public record Address(
        @NotBlank @Size(max = 200) @Schema(requiredMode = RequiredMode.REQUIRED) String street,
        @NotBlank @Size(max = 20) @HouseNumber @Schema(requiredMode = RequiredMode.REQUIRED) String houseNumber,
        @Size(max = 200) String addressSupplement,
        @NotBlank @Size(max = 20) @Schema(requiredMode = RequiredMode.REQUIRED) String zipCode,
        @NotBlank @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String city,
        @Pattern(regexp = "[A-Z]{2}") @Schema(description = "ISO 3166-1 alpha-2, default DE",
                requiredMode = RequiredMode.REQUIRED) String countryCode) {

    public static final String GERMANY = "DE";

    /** Trims all values, turns empty optional values into null and applies the default country. */
    public Address {
        street = strip(street);
        houseNumber = strip(houseNumber);
        addressSupplement = strip(addressSupplement);
        zipCode = strip(zipCode);
        city = strip(city);
        countryCode = countryCode == null || countryCode.isBlank() ? GERMANY : countryCode.strip();
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
