package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseContractClause.ConditionState;
import org.opentenancy.tenancy.LeaseContractClause.FixedTermReason;
import org.opentenancy.tenancy.LeaseContractRepository.StoredContract;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/**
 * Lease contracts (requirement 065): the wizard's draft, the preview, generating and signing. Contracts contain the
 * tenants' contact details: users with {@code LETTER_WRITE} and {@code PERSONAL_DATA_READ} (decision 208).
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/leases/{leaseId}")
@Tag(name = "Leases")
class LeaseContractController {

    private static final String CAN_WRITE = Permissions.LETTER_WRITE + " and " + Permissions.PERSONAL_DATA_READ;

    private final LeaseContractService service;
    private final ObjectMapper json;

    LeaseContractController(LeaseContractService service, ObjectMapper json) {
        this.service = service;
        this.json = json;
    }

    record ContractPartyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            String address) {

        @Override
        public String toString() {
            return "ContractPartyResponse[redacted]";
        }
    }

    record ContractUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            String floor,
            BigDecimal areaSqm,
            BigDecimal rooms) {
    }

    record OfferedClauseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseContractClause clause,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Chosen by the user; the others follow from "
                    + "the lease") boolean optional,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean chosenByDefault) {
    }

    record ContractAttachmentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String category,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "PDFs are appended to the contract")
            boolean pdf) {
    }

    record LeaseContractResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Jurisdiction jurisdiction,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean translation,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> clauses,
            LocalDate signedOn,
            Long signedDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record LeaseContractDraftResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) Jurisdiction jurisdiction,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Missing required data, e.g. NO_BANK_ACCOUNT; "
                    + "nothing can be generated while there are gaps") List<String> gaps,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractPartyResponse> landlords,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractPartyResponse> tenants,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractUnitResponse> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OfferedClauseResponse> clauses,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractAttachmentResponse> attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> equipment,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Three base rents (§ 551 BGB)")
            BigDecimal depositLimit,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Suggested limit of small repairs")
            BigDecimal smallRepairDefault,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LeaseContractResponse> contracts) {
    }

    record ContractKeyRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(99) Integer count) {
    }

    record ContractConditionRequest(
            ConditionState state,
            @Size(max = 2000) String text,
            @Size(max = 50) List<@NotBlank @Size(max = 200) String> equipment,
            @Size(max = 20) List<@Valid @NotNull ContractKeyRequest> keys) {

        LeaseContractService.Condition toCondition() {
            return new LeaseContractService.Condition(state, text == null || text.isBlank() ? null : text.strip(),
                    equipment == null ? List.of() : equipment.stream().map(String::strip).toList(),
                    keys == null ? List.of() : keys.stream()
                            .map(k -> new LeaseContractService.Key(k.kind().strip(), k.count())).toList());
        }
    }

    record LeaseContractRequest(
            @Schema(description = "Optional clauses chosen in the wizard") Set<LeaseContractClause> clauses,
            @Schema(description = "Required with an end date (§ 575 BGB)") FixedTermReason fixedTermReason,
            @Valid ContractConditionRequest condition,
            @DecimalMin("1.00") @Digits(integer = 6, fraction = 2) BigDecimal smallRepairLimit,
            @Size(max = 10) List<@NotNull Long> attachmentIds,
            @Schema(description = "Add an English convenience translation") Boolean translation) {

        LeaseContractService.ContractInput toInput() {
            return new LeaseContractService.ContractInput(clauses, fixedTermReason,
                    condition == null ? null : condition.toCondition(), smallRepairLimit, attachmentIds,
                    Boolean.TRUE.equals(translation));
        }
    }

    record ContractSignRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate signedOn,
            @Schema(description = "The signed scan, a document of the lease") Long signedDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping("/contract-draft")
    @PreAuthorize(Permissions.PERSONAL_DATA_READ)
    @Operation(operationId = "getLeaseContractDraft",
            summary = "What a lease contract would contain: data, gaps, clauses, attachments and the contracts so far")
    LeaseContractDraftResponse draft(@PathVariable long leaseId) {
        LeaseContractService.Draft draft = service.draft(leaseId);
        return new LeaseContractDraftResponse(draft.jurisdiction(), draft.gaps(),
                draft.landlords().stream().map(p -> new ContractPartyResponse(p.name(), p.address())).toList(),
                draft.tenants().stream().map(p -> new ContractPartyResponse(p.name(), p.address())).toList(),
                draft.units().stream().map(u -> new ContractUnitResponse(u.name(), u.type(), u.floor(), u.area(),
                        u.rooms())).toList(),
                draft.clauses().stream().map(c -> new OfferedClauseResponse(c.clause(), c.optional(),
                        c.chosenByDefault())).toList(),
                draft.attachments().stream().map(a -> new ContractAttachmentResponse(a.documentId(), a.category(),
                        a.fileName(), "application/pdf".equals(a.mimeType()))).toList(),
                draft.equipment(), draft.depositLimit(), LeaseContractService.SMALL_REPAIR_DEFAULT,
                draft.contracts().stream().map(this::response).toList());
    }

    @PostMapping(path = "/contracts/preview", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize(CAN_WRITE)
    @Operation(operationId = "previewLeaseContract", summary = "The lease contract as PDF without storing it",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> preview(@PathVariable long leaseId, @Valid @RequestBody LeaseContractRequest request) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename("Mietvertrag.pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.preview(leaseId, request.toInput()));
    }

    @PostMapping("/contracts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CAN_WRITE)
    @Operation(operationId = "createLeaseContract",
            summary = "Generate the lease contract and store it as document of the lease")
    LeaseContractResponse create(@PathVariable long leaseId, @Valid @RequestBody LeaseContractRequest request) {
        return response(service.create(leaseId, request.toInput()));
    }

    @PutMapping("/contracts/{id}/signed")
    @PreAuthorize(CAN_WRITE)
    @Operation(operationId = "signLeaseContract",
            summary = "Record the signing; sets the lease's contract date if it has none")
    LeaseContractResponse sign(@PathVariable long leaseId, @PathVariable long id,
            @Valid @RequestBody ContractSignRequest request) {
        return response(service.sign(leaseId, id, request.version(), request.signedOn(),
                request.signedDocumentId()));
    }

    private LeaseContractResponse response(StoredContract c) {
        List<String> clauses = json.readValue(c.clauses(),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        return new LeaseContractResponse(c.id(), c.documentId(), Jurisdiction.valueOf(c.jurisdiction()),
                c.language(), c.translation(), clauses, c.signedOn(), c.signedDocumentId(), c.createdAt(),
                c.version());
    }
}
