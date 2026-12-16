package org.opentenancy.tickets;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.InspectionRepository.Event;
import org.opentenancy.tickets.InspectionRepository.EventKind;
import org.opentenancy.tickets.InspectionRepository.InspectionData;
import org.opentenancy.tickets.InspectionRepository.InspectionView;
import org.opentenancy.tickets.InspectionRepository.Result;
import org.opentenancy.tickets.InspectionRepository.Status;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The inspection and maintenance plan (requirement 175): planned with MASTER_DATA_WRITE, completed and ordered with
 * TASK_WRITE, read by all staff (decision 467–471).
 */
@RestController
@Tag(name = "Inspections")
class InspectionController {

    private final InspectionService service;

    InspectionController(InspectionService service) {
        this.service = service;
    }

    record InspectionRequest(
            @NotNull Long propertyId,
            Long buildingId,
            Long unitId,
            @Schema(description = "The inspection belongs to this component; building and unit follow from it")
            Long componentId,
            @Schema(description = "Key of the catalogue entry it was made from") @Size(max = 40) String kind,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Min(1) @Max(240) Integer intervalMonths,
            @Schema(description = "Days before the due date the task appears; default 30") @Min(0) @Max(365)
            Integer leadDays,
            @Size(max = 200) String legalBasis,
            @Schema(description = "Date of the last inspection, if known") LocalDate lastDate,
            @Schema(description = "At most one of the three responsibles") Long responsibleUserId,
            Long responsibleContactId,
            Long serviceContractId,
            @Size(max = 2000) String notes,
            @Schema(description = "Required for updates") Integer version) {

        InspectionData data() {
            int responsibles = (responsibleUserId == null ? 0 : 1) + (responsibleContactId == null ? 0 : 1)
                    + (serviceContractId == null ? 0 : 1);
            if (responsibles > 1) {
                throw new FieldValidationException("responsibleUserId", "OneResponsible");
            }
            return new InspectionData(propertyId, buildingId, unitId, componentId, blank(kind), name.strip(),
                    intervalMonths, leadDays == null ? 30 : leadDays, blank(legalBasis), lastDate,
                    responsibleUserId, responsibleContactId, serviceContractId, blank(notes));
        }

        private static String blank(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }
    }

    record InspectionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long buildingId, Long unitId,
            @Schema(description = "Name of the building or unit") String place,
            Long componentId, String componentName, String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) int intervalMonths,
            @Schema(requiredMode = RequiredMode.REQUIRED) int leadDays,
            String legalBasis, LocalDate lastDate,
            Long responsibleUserId, Long responsibleContactId, Long serviceContractId,
            @Schema(description = "The user, service provider or contract provider") String responsibleName,
            @Schema(description = "The service provider who can be ordered") Long contractorId,
            String contractorName, String notes,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Completed, the last time without a proof document") boolean withoutProof,
            Result lastResult, LocalDate lastDoneDate, Long lastProofDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static InspectionResponse of(InspectionView v, LocalDate today) {
            InspectionData d = v.data();
            return new InspectionResponse(v.id(), d.propertyId(), v.propertyName(), d.buildingId(), d.unitId(),
                    v.place(), d.componentId(), v.componentName(), d.kind(), d.name(), d.intervalMonths(),
                    d.leadDays(), d.legalBasis(), d.lastDate(), d.responsibleUserId(), d.responsibleContactId(),
                    d.serviceContractId(), v.responsibleName(), v.contractorId(), v.contractorName(), d.notes(),
                    v.due(), v.status(today), v.withoutProof(),
                    v.lastDone() == null ? null : v.lastDone().result(),
                    v.lastDone() == null ? null : v.lastDone().date(),
                    v.lastDone() == null ? null : v.lastDone().documentId(), v.version());
        }

        @Override
        public String toString() {
            return "InspectionResponse[id=" + id + ", redacted]";
        }
    }

    record InspectionEventResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) EventKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            Result result, String note, Long documentId, String documentName, Long ticketId, Integer ticketNumber,
            String createdBy) {

        static InspectionEventResponse of(Event e) {
            return new InspectionEventResponse(e.id(), e.kind(), e.date(), e.result(), e.note(), e.documentId(),
                    e.documentName(), e.ticketId(), e.ticketNumber(), e.createdBy());
        }

        @Override
        public String toString() {
            return "InspectionEventResponse[id=" + id + ", redacted]";
        }
    }

    record CompletionRequest(@Schema(description = "Default today") LocalDate date, @NotNull Result result,
            @Size(max = 2000) String note,
            @Schema(description = "Proof: a document of the property") Long documentId,
            @Schema(description = "With defects: create a ticket") Boolean createTicket) {
    }

    record CompletionResponse(@Schema(requiredMode = RequiredMode.REQUIRED) InspectionResponse inspection,
            @Schema(description = "The ticket created for the defects") Long ticketId) {
    }

    record OrderResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long ticketId) {
    }

    record CatalogueEntryResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String key,
            @Schema(requiredMode = RequiredMode.REQUIRED) int intervalMonths, String legalBasis,
            ComponentType componentType) {
    }

    @GetMapping(ApiPaths.BASE + "/inspections")
    @Operation(operationId = "listInspections",
            summary = "Inspections of all properties or one, by due date; search in name, property, component",
            description = "Sortable by due, name, property.")
    PageResponse<InspectionResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false)
            @Schema(description = "A catalogue key, MAINTENANCE, or OWN for own inspections without key") String kind,
            @RequestParam(required = false) Status status, @RequestParam(required = false) Long responsibleUserId) {
        LocalDate today = service.today();
        return service.list(propertyId, kind, status, responsibleUserId, query)
                .map(v -> InspectionResponse.of(v, today));
    }

    @GetMapping(ApiPaths.BASE + "/inspections/catalogue")
    @Operation(operationId = "getInspectionCatalogue",
            summary = "Suggested inspections with interval and legal basis (not legal advice)")
    List<CatalogueEntryResponse> catalogue() {
        return InspectionCatalogue.ENTRIES.stream().map(e -> new CatalogueEntryResponse(e.key(), e.intervalMonths(),
                e.legalBasis(), e.componentType())).toList();
    }

    @GetMapping(ApiPaths.BASE + "/inspections/{id}")
    @Operation(operationId = "getInspection", summary = "An inspection")
    InspectionResponse get(@PathVariable long id) {
        return InspectionResponse.of(service.get(id), service.today());
    }

    @PostMapping(ApiPaths.BASE + "/inspections")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createInspection", summary = "Plan an inspection")
    ResponseEntity<InspectionResponse> create(@Valid @RequestBody InspectionRequest request) {
        long id = service.create(request.data());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/inspections/" + id))
                .body(InspectionResponse.of(service.get(id), service.today()));
    }

    @PutMapping(ApiPaths.BASE + "/inspections/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateInspection", summary = "Change an inspection")
    InspectionResponse update(@PathVariable long id, @Valid @RequestBody InspectionRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.update(id, request.version(), request.data());
        return InspectionResponse.of(service.get(id), service.today());
    }

    @DeleteMapping(ApiPaths.BASE + "/inspections/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteInspection", summary = "Delete an inspection with its history")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/inspections/{id}/completion")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "completeInspection",
            summary = "Record an inspection with result and proof; with defects optionally a ticket")
    CompletionResponse complete(@PathVariable long id, @Valid @RequestBody CompletionRequest request,
            Locale locale) {
        Long ticket = service.complete(id, new InspectionService.Completion(request.date(), request.result(),
                request.note() == null || request.note().isBlank() ? null : request.note().strip(),
                request.documentId(), Boolean.TRUE.equals(request.createTicket())), locale);
        return new CompletionResponse(InspectionResponse.of(service.get(id), service.today()), ticket);
    }

    @PostMapping(ApiPaths.BASE + "/inspections/{id}/order")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "orderInspection",
            summary = "A ticket with the responsible service provider as contractor, to send the order from")
    OrderResponse order(@PathVariable long id, Locale locale) {
        return new OrderResponse(service.order(id, locale));
    }

    @GetMapping(ApiPaths.BASE + "/inspections/{id}/events")
    @Operation(operationId = "listInspectionEvents", summary = "Completions and orders, newest first")
    List<InspectionEventResponse> events(@PathVariable long id) {
        return service.events(id).stream().map(InspectionEventResponse::of).toList();
    }

    @GetMapping(path = ApiPaths.BASE + "/properties/{propertyId}/inspection-plan.pdf",
            produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadInspectionPlan", summary = "The inspection plan of a property as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> pdf(@PathVariable long propertyId, @RequestParam(defaultValue = "de") String language) {
        byte[] file = service.planPdf(propertyId, "en".equals(language) ? Locale.ENGLISH : Locale.GERMAN);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("inspection-plan.pdf").build().toString())
                .body(file);
    }
}
