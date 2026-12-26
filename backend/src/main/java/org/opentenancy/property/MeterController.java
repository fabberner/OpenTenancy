package org.opentenancy.property;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.property.MeterRepository.MeterData;
import org.opentenancy.property.MeterRepository.MeterView;
import org.opentenancy.property.MeterRepository.ReadingData;
import org.opentenancy.property.MeterRepository.ReadingView;
import org.opentenancy.property.MeterService.LeaseReadings;
import org.opentenancy.property.MeterService.Replacement;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Meters and readings (requirement 013). Meters are master data; readings are recorded by accountants too. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Meters")
class MeterController {

    private final MeterService service;
    private final Clock clock;

    MeterController(MeterService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    record MeterRequest(
            @Schema(description = "Exactly one of buildingId and unitId") Long buildingId,
            Long unitId,
            @NotBlank @Size(max = 50) String officialId,
            @NotNull MeterType type,
            @NotNull MeasurementUnit measurementUnit,
            LocalDate installationDate,
            LocalDate calibratedUntil,
            @Schema(description = "Read by a metering service: tenants do not report it (decision 179)")
            Boolean readByService,
            @Schema(description = "Required for updates") Integer version) {

        MeterData data() {
            return new MeterData(buildingId, unitId, officialId.strip(), type, measurementUnit, installationDate,
                    calibratedUntil, Boolean.TRUE.equals(readByService));
        }
    }

    record MeterResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            Long buildingId,
            Long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Name of the unit or building") String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) String officialId,
            @Schema(requiredMode = RequiredMode.REQUIRED) MeterType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) MeasurementUnit measurementUnit,
            LocalDate installationDate,
            LocalDate calibratedUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Calibration date has passed (decision 50)")
            boolean calibrationExpired,
            Long replacedByMeterId,
            LocalDate removedDate,
            LocalDate lastReadingDate,
            BigDecimal lastReadingValue,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Read by a metering service (decision 179)")
            boolean readByService,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MeterResponse of(MeterView m, LocalDate today) {
            boolean expired = m.removedDate() == null && m.calibratedUntil() != null
                    && m.calibratedUntil().isBefore(today);
            return new MeterResponse(m.id(), m.propertyId(), m.buildingId(), m.unitId(), m.place(), m.officialId(),
                    m.type(), m.measurementUnit(), m.installationDate(), m.calibratedUntil(), expired,
                    m.replacedByMeterId(), m.removedDate(), m.lastReadingDate(), m.lastReadingValue(),
                    m.readByService(), m.version());
        }
    }

    record MeterReplacementRequest(
            @NotNull LocalDate date,
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal finalValue,
            @NotBlank @Size(max = 50) String officialId,
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal startValue,
            LocalDate calibratedUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record ReadingRequest(
            @NotNull LocalDate readingDate,
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal value,
            @Size(max = 200) String reader,
            @NotNull ReadingReason reason,
            @Schema(description = "Required for reason SPECIAL") @Size(max = 1000) String comment,
            @Schema(description = "Estimated for a failed device (§ 9a HeizkostenV)") Boolean estimated,
            @Schema(description = "Required for estimated values") @Size(max = 500) String estimateReason,
            @Schema(description = "Required for updates") Integer version) {

        ReadingData data() {
            return new ReadingData(readingDate, value, blankToNull(reader), reason, blankToNull(comment),
                    Boolean.TRUE.equals(estimated), blankToNull(estimateReason));
        }

        @Override
        public String toString() {
            return "ReadingRequest[readingDate=" + readingDate + ", redacted]";
        }
    }

    record ReadingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long meterId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal value,
            String reader,
            @Schema(requiredMode = RequiredMode.REQUIRED) ReadingReason reason,
            String comment,
            @Schema(description = "Photo of the meter") Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean estimated,
            String estimateReason,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "STAFF, TENANT_PORTAL, HANDOVER or IMPORT")
            String readerType,
            @Schema(description = "The request of a tenant the reading came from (requirement 060)")
            Long portalRequestId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ReadingResponse of(ReadingView r) {
            return new ReadingResponse(r.id(), r.meterId(), r.readingDate(), r.value(), r.reader(), r.reason(),
                    r.comment(), r.documentId(), r.estimated(), r.estimateReason(), r.readerType(),
                    r.portalRequestId(), r.version());
        }

        @Override
        public String toString() {
            return "ReadingResponse[id=" + id + ", redacted]";
        }
    }

    record LeaseMeterValue(
            @NotNull Long meterId,
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal value) {
    }

    record LeaseReadingsRequest(
            @NotNull LocalDate readingDate,
            @NotNull @Schema(description = "MOVE_IN or MOVE_OUT") ReadingReason reason,
            @Size(max = 200) String reader,
            @NotEmpty List<@Valid LeaseMeterValue> readings) {

        @Override
        public String toString() {
            return "LeaseReadingsRequest[readingDate=" + readingDate + ", reason=" + reason + ", redacted]";
        }
    }

    record MeterReadingCheckRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0")
            @Digits(integer = 11, fraction = 10) BigDecimal value) {

        @Override
        public String toString() {
            return "MeterReadingCheckRequest[readingDate=" + readingDate + ", redacted]";
        }
    }

    record MeterReadingCheckResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "OK, HIGH, LOW or NO_HISTORY") String level,
            @Schema(description = "Consumption per day compared with the period before; null without history")
            BigDecimal factor,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Why the value is refused; empty if accepted")
            List<String> errors) {
    }

    // Meters

    @GetMapping("/properties/{propertyId}/meters")
    @Operation(operationId = "listMeters", summary = "Meters of the buildings and units of the property")
    List<MeterResponse> list(@PathVariable long propertyId) {
        return service.list(propertyId).stream().map(this::response).toList();
    }

    @PostMapping("/properties/{propertyId}/meters")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createMeter", summary = "Add a meter to a building or unit")
    ResponseEntity<MeterResponse> create(@PathVariable long propertyId, @Valid @RequestBody MeterRequest request) {
        MeterResponse created = response(service.create(propertyId, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/meters/"
                + created.id())).body(created);
    }

    @PutMapping("/properties/{propertyId}/meters/{meterId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateMeter", summary = "Change a meter")
    MeterResponse update(@PathVariable long propertyId, @PathVariable long meterId,
            @Valid @RequestBody MeterRequest request) {
        return response(service.update(propertyId, meterId, version(request.version()), request.data()));
    }

    @DeleteMapping("/properties/{propertyId}/meters/{meterId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteMeter", summary = "Delete a meter without readings")
    ResponseEntity<Void> delete(@PathVariable long propertyId, @PathVariable long meterId,
            @RequestParam int version) {
        service.delete(propertyId, meterId, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/properties/{propertyId}/meters/{meterId}/replacement")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "replaceMeter",
            summary = "Replace a meter: final reading of the old one, the new meter with its start reading")
    MeterResponse replace(@PathVariable long propertyId, @PathVariable long meterId,
            @Valid @RequestBody MeterReplacementRequest request) {
        return response(service.replace(propertyId, meterId, request.version(), new Replacement(request.date(),
                request.finalValue(), request.officialId().strip(), request.startValue(),
                request.calibratedUntil())));
    }

    // Readings

    @GetMapping("/meters/{meterId}/readings")
    @Operation(operationId = "listMeterReadings", summary = "Readings of a meter, newest first")
    List<ReadingResponse> readings(@PathVariable long meterId) {
        return service.readings(meterId).stream().map(ReadingResponse::of).toList();
    }

    @PostMapping("/meters/{meterId}/reading-check")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "checkMeterReading",
            summary = "Check a value against the readings before its date, e.g. a correction while approving a "
                    + "tenant's reading (nothing is stored)")
    MeterReadingCheckResponse checkReading(@PathVariable long meterId,
            @Valid @RequestBody MeterReadingCheckRequest request) {
        ReadingPlausibility.Check check = service.checkReading(meterId, request.readingDate(), request.value());
        return new MeterReadingCheckResponse(check.level().name(), check.factor(), check.errors());
    }

    @PostMapping("/meters/{meterId}/readings")
    @PreAuthorize(Permissions.METER_READING_WRITE)
    @Operation(operationId = "createMeterReading", summary = "Record a reading")
    ResponseEntity<ReadingResponse> createReading(@PathVariable long meterId,
            @Valid @RequestBody ReadingRequest request) {
        ReadingResponse created = ReadingResponse.of(service.createReading(meterId, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/meters/" + meterId + "/readings/"
                + created.id())).body(created);
    }

    @PutMapping("/meters/{meterId}/readings/{readingId}")
    @PreAuthorize(Permissions.METER_READING_WRITE)
    @Operation(operationId = "updateMeterReading", summary = "Change a reading")
    ReadingResponse updateReading(@PathVariable long meterId, @PathVariable long readingId,
            @Valid @RequestBody ReadingRequest request) {
        return ReadingResponse.of(service.updateReading(meterId, readingId, version(request.version()),
                request.data()));
    }

    @DeleteMapping("/meters/{meterId}/readings/{readingId}")
    @PreAuthorize(Permissions.METER_READING_WRITE)
    @Operation(operationId = "deleteMeterReading", summary = "Delete a reading")
    ResponseEntity<Void> deleteReading(@PathVariable long meterId, @PathVariable long readingId,
            @RequestParam int version) {
        service.deleteReading(meterId, readingId, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/meters/{meterId}/readings/{readingId}/photo",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.METER_READING_WRITE)
    @Operation(operationId = "attachMeterReadingPhoto",
            summary = "Store a photo of the meter as picture of the property and link it to the reading")
    ReadingResponse attachPhoto(@PathVariable long meterId, @PathVariable long readingId,
            @RequestPart("file") MultipartFile file) {
        return ReadingResponse.of(service.attachPhoto(meterId, readingId, file.getOriginalFilename(),
                file.getSize(), file));
    }

    // Leases

    @GetMapping("/leases/{leaseId}/meters")
    @Operation(operationId = "listLeaseMeters", summary = "Meters in use in the units of the lease")
    List<MeterResponse> leaseMeters(@PathVariable long leaseId) {
        return service.metersOfLease(leaseId).stream().map(this::response).toList();
    }

    @PostMapping("/leases/{leaseId}/meter-readings")
    @PreAuthorize(Permissions.METER_READING_WRITE)
    @Operation(operationId = "recordLeaseMeterReadings",
            summary = "Record move-in or move-out readings of the meters of the lease's units")
    List<ReadingResponse> recordLeaseReadings(@PathVariable long leaseId,
            @Valid @RequestBody LeaseReadingsRequest request) {
        Map<Long, BigDecimal> values = new LinkedHashMap<>();
        request.readings().forEach(r -> values.put(r.meterId(), r.value()));
        return service.recordLeaseReadings(leaseId, new LeaseReadings(request.readingDate(), request.reason(),
                blankToNull(request.reader()), values)).stream().map(ReadingResponse::of).toList();
    }

    private MeterResponse response(MeterView meter) {
        return MeterResponse.of(meter, LocalDate.now(clock));
    }

    private static int version(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
