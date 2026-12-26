package org.opentenancy.portal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.portal.PortalRequestService.Photo;
import org.opentenancy.portal.RequestApi.PortalRequestResponse;
import org.opentenancy.property.TenantMeters;
import org.opentenancy.property.TenantMeters.OpenReadingRequest;
import org.opentenancy.property.TenantMeters.Plausibility;
import org.opentenancy.property.TenantMeters.TenantMeter;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.tenancy.LeaseStatus;
import org.opentenancy.tenancy.PortalLeaseQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Meter readings by tenants in the portal (requirement 060, decisions 179-183): the meters of the current leases, the
 * plausibility check while typing, sending the readings with one photo each, and open reading requests.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalMeterController {

    private final PortalScope scopes;
    private final PortalLeaseQuery leases;
    private final TenantMeters meters;
    private final PortalRequestService requests;
    private final ObjectMapper json;

    PortalMeterController(PortalScope scopes, PortalLeaseQuery leases, TenantMeters meters,
            PortalRequestService requests, ObjectMapper json) {
        this.scopes = scopes;
        this.leases = leases;
        this.meters = meters;
        this.requests = requests;
        this.json = json;
    }

    record PortalMeterResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long meterId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String officialId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String measurementUnit,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Decimals a value may have") int decimals,
            LocalDate lastReadingDate,
            BigDecimal lastReadingValue) {

        static PortalMeterResponse of(TenantMeter m) {
            return new PortalMeterResponse(m.meterId(), m.leaseId(), m.unitName(), m.officialId(), m.type(),
                    m.measurementUnit(), m.decimals(), m.lastReadingDate(), m.lastReadingValue());
        }
    }

    record ReadingCheckRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long meterId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull
            @Digits(integer = 11, fraction = 10) BigDecimal value) {
    }

    record ReadingCheckResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Why the value is refused; empty if accepted")
            List<String> errors,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "OK, HIGH, LOW or NO_HISTORY") String level,
            @Schema(description = "Consumption per day compared with the last period") BigDecimal factor,
            LocalDate lastReadingDate,
            BigDecimal lastReadingValue) {

        static ReadingCheckResponse of(Plausibility p) {
            return new ReadingCheckResponse(p.errors(), p.level(), p.factor(), p.lastReadingDate(),
                    p.lastReadingValue());
        }
    }

    record PortalReadingRequestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reason) {

        static PortalReadingRequestResponse of(OpenReadingRequest r) {
            return new PortalReadingRequestResponse(r.id(), r.leaseId(), r.propertyName(), r.readingDate(),
                    r.deadline(), r.reason());
        }
    }

    record ReadingsForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The lease the meters belong to")
            @NotNull Long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "JSON: {\"readingRequestId\": …, \"readings\": [{\"meterId\": …, "
                            + "\"readingDate\": …, \"value\": …, \"confirmed\": …}]}")
            @NotNull String data,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "One photo per reading, in the same order")
            @NotNull List<MultipartFile> photos) {

        @Override
        public String toString() {
            return "ReadingsForm[leaseId=" + leaseId + ", redacted]";
        }
    }

    @GetMapping("/meters")
    @Operation(operationId = "listPortalMeters",
            summary = "The meters the tenant reports: those of the units of the current leases")
    List<PortalMeterResponse> list(PortalAuthentication authentication) {
        return meters.ofLeases(currentLeases(authentication)).stream().map(PortalMeterResponse::of).toList();
    }

    @PostMapping("/meters/check")
    @Operation(operationId = "checkPortalReading", summary = "Check a value before sending it (nothing is stored)")
    ReadingCheckResponse check(PortalAuthentication authentication, @Valid @RequestBody ReadingCheckRequest request) {
        if (!currentLeases(authentication).contains(request.leaseId())) {
            throw PortalScope.notFound();
        }
        return ReadingCheckResponse.of(meters.check(request.leaseId(), request.meterId(), request.readingDate(),
                request.value()));
    }

    @GetMapping("/reading-requests")
    @Operation(operationId = "listPortalReadingRequests", summary = "Open requests to report meter readings")
    List<PortalReadingRequestResponse> readingRequests(PortalAuthentication authentication) {
        Set<Long> current = currentLeases(authentication);
        return current.isEmpty() ? List.of()
                : meters.openRequests(current).stream().map(PortalReadingRequestResponse::of).toList();
    }

    @PostMapping(path = "/meter-readings", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "reportPortalReadings",
            summary = "Send meter readings with one photo each (JPEG, PNG or WebP up to 20 MB)",
            description = "Creates a request of type METER_READING; photos are stored without metadata.")
    ResponseEntity<PortalRequestResponse> report(PortalAuthentication authentication,
            @Valid @ModelAttribute ReadingsForm form) {
        if (!currentLeases(authentication).contains(form.leaseId())) {
            throw PortalScope.notFound();
        }
        JsonNode payload;
        try {
            payload = json.readTree(form.data());
        } catch (RuntimeException _) {
            throw new FieldValidationException("data", "Json");
        }
        List<Photo> photos = new ArrayList<>();
        for (MultipartFile file : form.photos()) {
            if (file.getSize() > RequestAttachments.MAX_BYTES) {
                throw new FieldValidationException("photos", "FileSize");
            }
            try {
                photos.add(new Photo(file.getOriginalFilename(), file.getBytes()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        PortalRequestResponse created = PortalRequestResponse.of(requests.submitReadings(authentication,
                form.leaseId(), payload, photos));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/portal/requests/" + created.id()))
                .body(created);
    }

    /** Current and future leases of the portal user, as a tenant. */
    private Set<Long> currentLeases(PortalAuthentication authentication) {
        Set<Long> ids = scopes.of(authentication).leaseIds();
        if (ids.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(leases.leases(ids).stream()
                .filter(l -> l.status() == LeaseStatus.ACTIVE || l.status() == LeaseStatus.TERMINATED
                        || l.status() == LeaseStatus.FUTURE)
                .map(PortalLeaseQuery.PortalLease::id).toList());
    }
}
