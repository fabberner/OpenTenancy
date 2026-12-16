package org.opentenancy.metering;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.opentenancy.metering.ConsumptionInformationService.Channel;
import org.opentenancy.metering.MeteringRepository.BillingUnitRow;
import org.opentenancy.metering.MeteringRepository.FileProfile;
import org.opentenancy.metering.MeteringRepository.Information;
import org.opentenancy.metering.MeteringRepository.ResidentialUnitRow;
import org.opentenancy.metering.MeteringRepository.ServiceData;
import org.opentenancy.metering.MeteringRepository.ServiceRow;
import org.opentenancy.metering.MeteringRepository.UnitMonth;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Metering services, their units and the consumption (requirement 183, decisions 522–525). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Consumption")
class MeteringController {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;

    private final MeteringAccessService accesses;
    private final ConsumptionInformationService information;
    private final MeteringRepository repository;

    MeteringController(MeteringAccessService accesses, ConsumptionInformationService information,
            MeteringRepository repository) {
        this.accesses = accesses;
        this.information = information;
        this.repository = repository;
    }

    record MeteringServiceRequest(
            @NotNull @Size(max = 100) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "FILE: no web service, data come as files")
            @NotNull AuthType authType,
            @Schema(description = "Base address of the web service, e.g. https://api.example.com/eed/v1")
            @Size(max = 500) String baseUrl,
            @Size(max = 200) String username,
            @Schema(description = "Password (BASIC) or client secret (OAUTH2); empty keeps the stored one")
            @Size(max = 1000) String secret,
            @Size(max = 500) String tokenUrl,
            @Size(max = 200) String clientId,
            @Schema(description = "Required for updates") Integer version) {

        ServiceData data() {
            return new ServiceData(name, blank(baseUrl), authType, blank(username), blank(tokenUrl), blank(clientId));
        }

        @Override
        public String toString() {
            return "MeteringServiceRequest[" + authType + ", redacted]";
        }
    }

    record MeteringFileProfile(
            @Schema(requiredMode = RequiredMode.REQUIRED) String billingUnit,
            @Schema(requiredMode = RequiredMode.REQUIRED) String residentialUnit,
            @Schema(requiredMode = RequiredMode.REQUIRED) String month,
            @Schema(requiredMode = RequiredMode.REQUIRED) String service,
            @Schema(requiredMode = RequiredMode.REQUIRED) String amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unit,
            String benchmark) {

        static MeteringFileProfile of(FileProfile p) {
            return p == null ? null : new MeteringFileProfile(p.billingUnit(), p.residentialUnit(), p.month(),
                    p.service(), p.amount(), p.unit(), p.benchmark());
        }
    }

    record MeteringServiceResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) AuthType authType,
            String baseUrl,
            String username,
            String tokenUrl,
            String clientId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "A secret is stored (never sent)")
            boolean secretStored,
            MeteringFileProfile fileProfile,
            Instant lastFetchAt,
            @Schema(description = "Kind of the last failed fetch, e.g. UNAUTHORIZED") String lastProblem,
            @Schema(requiredMode = RequiredMode.REQUIRED) int failures,
            @Schema(requiredMode = RequiredMode.REQUIRED) int billingUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Residential units without a unit")
            int unmapped,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MeteringServiceResponse of(ServiceRow s) {
            return new MeteringServiceResponse(s.id(), s.name(), s.authType(), s.baseUrl(), s.username(),
                    s.tokenUrl(), s.clientId(), s.secret() != null, MeteringFileProfile.of(s.fileProfile()),
                    s.lastFetchAt(), s.lastProblem(), s.failures(), s.billingUnits(), s.unmapped(), s.version());
        }
    }

    record MeteringResidentialUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mscNumber,
            String pmNumber,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> remarkCodes,
            @Schema(description = "Newest month with data") YearMonth lastPeriod,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MeteringResidentialUnitResponse of(ResidentialUnitRow r) {
            return new MeteringResidentialUnitResponse(r.id(), r.mscNumber(), r.pmNumber(), r.unitId(), r.unitName(),
                    r.remarkCodes(), r.lastPeriod(), r.version());
        }
    }

    record MeteringBillingUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mscNumber,
            String pmNumber,
            Long propertyId,
            String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean consumptionData,
            YearMonth serviceStart,
            YearMonth lastPeriod,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> remarkCodes,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MeteringResidentialUnitResponse> residentialUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MeteringBillingUnitResponse of(BillingUnitRow b, List<ResidentialUnitRow> residential) {
            return new MeteringBillingUnitResponse(b.id(), b.mscNumber(), b.pmNumber(), b.propertyId(),
                    b.propertyName(), b.consumptionData(), b.serviceStart(), b.lastPeriod(), b.remarkCodes(),
                    residential.stream().filter(r -> r.billingUnitId() == b.id())
                            .map(MeteringResidentialUnitResponse::of).toList(), b.version());
        }
    }

    record MeteringPropertyMapping(Long propertyId, @NotNull Integer version) {
    }

    record MeteringUnitMapping(Long unitId, @NotNull Integer version) {
    }

    record MeteringTestResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int billingUnits) {
    }

    record MeteringImportProblem(@Schema(requiredMode = RequiredMode.REQUIRED) int row,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code) {
    }

    record MeteringResultResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int billingUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) int residentialUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) int values,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Residential units without a unit")
            int unmapped,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MeteringImportProblem> problems) {

        static MeteringResultResponse of(MeteringAccessService.Result r) {
            return new MeteringResultResponse(r.billingUnits(), r.residentialUnits(), r.values(), r.unmapped(),
                    r.problems().stream().map(p -> new MeteringImportProblem(p.row(), p.code())).toList());
        }
    }

    record MeteringFilePreview(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> headers,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<List<String>> rows,
            MeteringFileProfile profile) {
    }

    record ConsumptionValueResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) YearMonth period,
            @Schema(requiredMode = RequiredMode.REQUIRED) MeteredService service,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitOfMeasure unitOfMeasure,
            BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean converted,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean estimated,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean errors,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> remarkCodes,
            BigDecimal benchmark) {

        static ConsumptionValueResponse of(UnitMonth m) {
            var v = m.value();
            return new ConsumptionValueResponse(m.period(), v.service(), v.unitOfMeasure(), v.amount(), v.converted(),
                    v.estimated(), v.errors(), v.remarkCodes(), v.benchmark());
        }
    }

    record ConsumptionSentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) YearMonth period,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Channel channel,
            Long documentId) {

        static ConsumptionSentResponse of(Information i) {
            return new ConsumptionSentResponse(i.period(), i.leaseId(), Channel.valueOf(i.channel()), i.documentId());
        }
    }

    record UnitConsumptionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ConsumptionValueResponse> months,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ConsumptionSentResponse> sent) {
    }

    record PropertyConsumptionUnit(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Assigned to a residential unit")
            boolean mapped,
            YearMonth lastPeriod,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> remarkCodes) {
    }

    record ConsumptionGenerated(
            @Schema(requiredMode = RequiredMode.REQUIRED) int portal,
            @Schema(requiredMode = RequiredMode.REQUIRED) int email,
            @Schema(requiredMode = RequiredMode.REQUIRED) int letter) {
    }

    @GetMapping("/metering-services")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "listMeteringServices", summary = "Accesses to metering companies")
    List<MeteringServiceResponse> list() {
        return accesses.list().stream().map(MeteringServiceResponse::of).toList();
    }

    @PostMapping("/metering-services")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createMeteringService", summary = "Add the access to a metering company")
    MeteringServiceResponse create(@Valid @RequestBody MeteringServiceRequest request) {
        return MeteringServiceResponse.of(accesses.create(request.data(), request.secret()));
    }

    @PutMapping("/metering-services/{id}")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "updateMeteringService", summary = "Change the access; an empty secret keeps it")
    MeteringServiceResponse update(@PathVariable long id, @Valid @RequestBody MeteringServiceRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return MeteringServiceResponse.of(accesses.update(id, request.version(), request.data(), request.secret()));
    }

    @DeleteMapping("/metering-services/{id}")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteMeteringService", summary = "Remove the access with its units and data")
    void delete(@PathVariable long id, @RequestParam int version) {
        accesses.delete(id, version);
    }

    @PostMapping("/metering-services/{id}/test")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "testMeteringService", summary = "Sign in and count the billing units")
    MeteringTestResponse test(@PathVariable long id) {
        return new MeteringTestResponse(accesses.test(id).billingUnits());
    }

    @PostMapping("/metering-services/{id}/fetch")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "fetchMeteringService", summary = "Fetch billing units and consumption now")
    MeteringResultResponse fetch(@PathVariable long id) {
        return MeteringResultResponse.of(accesses.fetch(id));
    }

    @GetMapping("/metering-services/{id}/billing-units")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "listMeteringBillingUnits",
            summary = "Billing units of the access with their residential units and mapping")
    List<MeteringBillingUnitResponse> billingUnits(@PathVariable long id) {
        List<BillingUnitRow> units = accesses.billingUnits(id);
        List<ResidentialUnitRow> residential = accesses.residentialUnits(units.stream().map(BillingUnitRow::id)
                .toList());
        return units.stream().map(u -> MeteringBillingUnitResponse.of(u, residential)).toList();
    }

    @PutMapping("/metering-billing-units/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "mapMeteringBillingUnit", summary = "Assign a billing unit to a property")
    MeteringBillingUnitResponse mapBillingUnit(@PathVariable long id,
            @Valid @RequestBody MeteringPropertyMapping request) {
        BillingUnitRow unit = accesses.mapBillingUnit(id, request.version(), request.propertyId());
        return MeteringBillingUnitResponse.of(unit, accesses.residentialUnits(List.of(unit.id())));
    }

    @PutMapping("/metering-residential-units/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "mapMeteringResidentialUnit", summary = "Assign a residential unit to a unit")
    MeteringResidentialUnitResponse mapResidentialUnit(@PathVariable long id,
            @Valid @RequestBody MeteringUnitMapping request) {
        return MeteringResidentialUnitResponse.of(accesses.mapResidentialUnit(id, request.version(),
                request.unitId()));
    }

    @PostMapping(path = "/metering-services/{id}/file-preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "previewMeteringFile", summary = "The columns and first rows of a consumption file")
    MeteringFilePreview preview(@PathVariable long id, @RequestPart("file") MultipartFile file) {
        MeteringAccessService.Preview preview = accesses.preview(id, bytes(file));
        return new MeteringFilePreview(preview.headers(), preview.rows(), MeteringFileProfile.of(preview.profile()));
    }

    @PostMapping(path = "/metering-services/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "importMeteringFile",
            summary = "Import a consumption file (CSV or Excel) with the named columns; the columns are saved")
    MeteringResultResponse importFile(@PathVariable long id, @RequestPart("file") MultipartFile file,
            @RequestParam String billingUnit, @RequestParam String residentialUnit, @RequestParam String month,
            @RequestParam String service, @RequestParam String amount, @RequestParam String unit,
            @RequestParam(required = false) String benchmark) {
        FileProfile profile = new FileProfile(billingUnit, residentialUnit, month, service, amount, unit,
                benchmark == null || benchmark.isBlank() ? null : benchmark);
        return MeteringResultResponse.of(accesses.importFile(id, bytes(file), profile));
    }

    @PostMapping("/consumption-information/generate")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "generateConsumptionInformation",
            summary = "Create the information of a month for units with data that got none yet")
    ConsumptionGenerated generate(@RequestParam(required = false) YearMonth month) {
        Map<Channel, Integer> created = information.generate(month == null ? information.currentPeriod() : month);
        return new ConsumptionGenerated(created.getOrDefault(Channel.PORTAL, 0),
                created.getOrDefault(Channel.EMAIL, 0), created.getOrDefault(Channel.LETTER, 0));
    }

    @GetMapping(path = "/consumption-information/letters", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "downloadConsumptionLetters",
            summary = "The information of a month for tenants without portal and email, as one PDF to print",
            responses = @ApiResponse(responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letters(@RequestParam YearMonth month) {
        byte[] pdf = information.letters(month);
        if (pdf == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"consumption-letters-" + month
                        + ".pdf\"")
                .body(pdf);
    }

    @GetMapping("/units/{id}/consumption")
    @Operation(operationId = "getUnitConsumption",
            summary = "Monthly consumption of a unit (last 24 months) and the information sent")
    UnitConsumptionResponse unitConsumption(@PathVariable long id) {
        ConsumptionInformationService.UnitConsumption consumption = information.ofUnit(id);
        return new UnitConsumptionResponse(consumption.months().stream().map(ConsumptionValueResponse::of).toList(),
                consumption.information().stream().map(ConsumptionSentResponse::of).toList());
    }

    @GetMapping("/properties/{id}/consumption")
    @Operation(operationId = "listPropertyConsumption",
            summary = "Units of a property: assigned to the metering company, newest month, remark codes")
    List<PropertyConsumptionUnit> propertyConsumption(@PathVariable long id) {
        return repository.propertyUnits(id).stream().map(u -> new PropertyConsumptionUnit(u.unitId(), u.unitName(),
                u.mapped(), u.lastPeriod(), u.remarkCodes())).toList();
    }

    private static byte[] bytes(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_FILE_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
