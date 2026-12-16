package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSING_ENTITLEMENT;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.opentenancy.jooq.tables.records.HousingEntitlementRecord;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jooq.DSLContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The details of a housing entitlement certificate (WBS) of a contact (requirement 047, decision 139): sensitive
 * personal data, readable and changeable only with access to personal data; never part of the portal.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/documents/{id}/housing-entitlement")
@Tag(name = "Documents")
@PreAuthorize(Permissions.PERSONAL_DATA_READ)
class HousingEntitlementController {

    private final DSLContext dsl;

    HousingEntitlementController(DSLContext dsl) {
        this.dsl = dsl;
    }

    record HousingEntitlementRequest(
            @Size(max = 200) String issuingAuthority,
            LocalDate issuedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate validUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(20) Integer householdSize,
            @DecimalMin("0.5") @Digits(integer = 2, fraction = 1) BigDecimal maxRooms,
            @DecimalMin("1") @Digits(integer = 6, fraction = 2) BigDecimal maxAreaSqm,
            @Schema(description = "Type or income limit, e.g. \"WBS 140\"") @Size(max = 100) String type,
            @Schema(description = "Required to change existing details") Integer version) {

        @Override
        public String toString() {
            return "HousingEntitlementRequest[redacted]";
        }
    }

    record HousingEntitlementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            String issuingAuthority,
            LocalDate issuedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED) int householdSize,
            BigDecimal maxRooms,
            BigDecimal maxAreaSqm,
            String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static HousingEntitlementResponse of(HousingEntitlementRecord r) {
            return new HousingEntitlementResponse(r.getDocumentId(), r.getContactId(), r.getIssuingAuthority(),
                    r.getIssuedOn(), r.getValidUntil(), r.getHouseholdSize(), r.getMaxRooms(), r.getMaxAreaSqm(),
                    r.getType(), r.getVersion());
        }

        @Override
        public String toString() {
            return "HousingEntitlementResponse[documentId=" + documentId + ", redacted]";
        }
    }

    @GetMapping
    @Operation(operationId = "getHousingEntitlement", summary = "Details of a WBS (404 if none are recorded yet)")
    @Transactional(readOnly = true)
    HousingEntitlementResponse get(@PathVariable long id) {
        return dsl.selectFrom(HOUSING_ENTITLEMENT).where(HOUSING_ENTITLEMENT.DOCUMENT_ID.eq(id))
                .fetchOptional(HousingEntitlementResponse::of)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PutMapping
    @Operation(operationId = "saveHousingEntitlement",
            summary = "Record or change the details of a WBS; the validity is also the document's validity")
    @Transactional
    HousingEntitlementResponse save(@PathVariable long id, @Valid @RequestBody HousingEntitlementRequest request) {
        var document = dsl.select(DOCUMENT.CATEGORY, DOCUMENT.CONTACT_ID).from(DOCUMENT).where(DOCUMENT.ID.eq(id))
                .fetchOptional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!DocumentCategory.HOUSING_ENTITLEMENT.name().equals(document.value1()) || document.value2() == null) {
            throw new FieldValidationException("category", "HousingEntitlementForContact");
        }
        if (request.issuedOn() != null && request.issuedOn().isAfter(request.validUntil())) {
            throw new FieldValidationException("validUntil", "ValidPeriod");
        }
        HousingEntitlementRecord existing = dsl.selectFrom(HOUSING_ENTITLEMENT)
                .where(HOUSING_ENTITLEMENT.DOCUMENT_ID.eq(id)).fetchOne();
        if (existing == null) {
            dsl.insertInto(HOUSING_ENTITLEMENT)
                    .set(HOUSING_ENTITLEMENT.DOCUMENT_ID, id)
                    .set(HOUSING_ENTITLEMENT.CONTACT_ID, document.value2())
                    .set(values(request))
                    .execute();
        } else {
            if (request.version() == null || !request.version().equals(existing.getVersion())) {
                throw new ConcurrentModificationException();
            }
            dsl.update(HOUSING_ENTITLEMENT).set(values(request))
                    .where(HOUSING_ENTITLEMENT.DOCUMENT_ID.eq(id)).execute();
        }
        dsl.update(DOCUMENT).set(DOCUMENT.VALID_UNTIL, request.validUntil()).where(DOCUMENT.ID.eq(id)).execute();
        return get(id);
    }

    private static java.util.Map<org.jooq.Field<?>, Object> values(HousingEntitlementRequest r) {
        java.util.Map<org.jooq.Field<?>, Object> values = new java.util.HashMap<>();
        values.put(HOUSING_ENTITLEMENT.ISSUING_AUTHORITY, blankToNull(r.issuingAuthority()));
        values.put(HOUSING_ENTITLEMENT.ISSUED_ON, r.issuedOn());
        values.put(HOUSING_ENTITLEMENT.VALID_UNTIL, r.validUntil());
        values.put(HOUSING_ENTITLEMENT.HOUSEHOLD_SIZE, r.householdSize());
        values.put(HOUSING_ENTITLEMENT.MAX_ROOMS, r.maxRooms());
        values.put(HOUSING_ENTITLEMENT.MAX_AREA_SQM, r.maxAreaSqm());
        values.put(HOUSING_ENTITLEMENT.TYPE, blankToNull(r.type()));
        return values;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
