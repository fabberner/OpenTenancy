package org.opentenancy.property;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.validation.Period;
import org.opentenancy.shared.validation.ValidPeriod;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Request and response bodies of the ownership API (requirement 004). */
final class OwnershipApi {

    private OwnershipApi() {
    }

    @ValidPeriod
    @ShareAtMostOne
    record OwnershipRequest(
            @NotNull Long ownerContactId,
            @Schema(description = "A unit of the property; empty for the whole property") Long unitId,
            @NotNull @Min(1) @Max(10_000) Integer shareNumerator,
            @NotNull @Min(1) @Max(10_000) Integer shareDenominator,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(description = "Letters about the unit go to this owner only (requirement 215); default false")
            Boolean letterRecipient,
            @Schema(description = "Required for updates: version of the loaded ownership") Integer version)
            implements Period {

        OwnershipData toData() {
            return new OwnershipData(unitId, ownerContactId, shareNumerator, shareDenominator, validFrom, validTo,
                    Boolean.TRUE.equals(letterRecipient));
        }
    }

    record OwnershipResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(description = "Empty for the whole property") Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long ownerContactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ownerName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareDenominator,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Relative to today in Europe/Berlin")
            OwnershipStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Letters about the unit go to this owner only (requirement 215)")
            boolean letterRecipient,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static OwnershipResponse of(Ownership ownership, LocalDate today) {
            OwnershipData d = ownership.data();
            return new OwnershipResponse(ownership.id(), ownership.propertyId(), ownership.propertyName(),
                    d.unitId(), ownership.unitName(), d.ownerContactId(), ownership.ownerName(), d.shareNumerator(),
                    d.shareDenominator(), d.validFrom(), d.validTo(), OwnershipStatus.of(d, today),
                    d.letterRecipient(), ownership.version());
        }

        @Override
        public String toString() {
            return "OwnershipResponse[id=" + id + ", redacted]";
        }
    }

    record ShareTotalResponse(
            @Schema(description = "Empty for the whole property") Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Reduced fraction, e.g. 3/4") String total,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The shares add up to 1/1") boolean complete) {

        static ShareTotalResponse of(ShareTotal total) {
            return new ShareTotalResponse(total.unitId(), total.unitName(), total.fraction(), total.complete());
        }
    }

    record PropertyOwnershipsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Current ownerships first, then future and former ones")
            List<OwnershipResponse> ownerships,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sum of the current shares per scope that has current ownerships")
            List<ShareTotalResponse> shareTotals) {
    }

    /** {@code shareNumerator} is not greater than {@code shareDenominator}; reported at the numerator. */
    @Documented
    @Constraint(validatedBy = ShareAtMostOneValidator.class)
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @interface ShareAtMostOne {

        String message() default "The share must not be greater than 1/1";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    static class ShareAtMostOneValidator implements ConstraintValidator<ShareAtMostOne, OwnershipRequest> {

        @Override
        public boolean isValid(OwnershipRequest request, ConstraintValidatorContext context) {
            if (request == null || request.shareNumerator() == null || request.shareDenominator() == null
                    || request.shareNumerator() <= request.shareDenominator()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("shareNumerator")
                    .addConstraintViolation();
            return false;
        }
    }
}
