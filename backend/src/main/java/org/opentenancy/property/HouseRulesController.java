package org.opentenancy.property;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.HouseRulesRepository.Version;
import org.opentenancy.property.HouseRulesText.Section;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * House rules of a property (requirements 079, 173): versions, the form, the sample text to edit, the text of a version
 * to revise, the preview and a new version.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/properties/{propertyId}/house-rules")
@Tag(name = "House rules")
class HouseRulesController {

    private static final String WRITE = Permissions.MASTER_DATA_WRITE + " and " + Permissions.LETTER_WRITE;

    private final HouseRulesService service;

    HouseRulesController(HouseRulesService service) {
        this.service = service;
    }

    record HouseRulesVersionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(description = "The PDF; empty if the document was deleted") Long documentId,
            String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The current version, shared with the tenants") boolean current) {

        static HouseRulesVersionResponse of(Version v, boolean current) {
            return new HouseRulesVersionResponse(v.id(), v.validFrom(), v.documentId(), v.fileName(), v.language(),
                    current);
        }
    }

    record HouseRulesResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Newest first")
            List<HouseRulesVersionResponse> versions,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The form of a new version: the newest version's or the defaults")
            HouseRulesForm form) {
    }

    record HouseRulesRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Valid HouseRulesForm form,
            @Schema(description = "The edited text (requirement 173); without it the sample text of the form")
            @Size(min = 1, max = HouseRulesText.MAX_SECTIONS) List<@Valid @NotNull Section> sections,
            @Schema(description = "Default today; not before the current version") LocalDate validFrom) {
    }

    record HouseRulesProposalRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Valid HouseRulesForm form) {
    }

    record HouseRulesDraftResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) HouseRulesForm form,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The text by section, to edit")
            List<Section> sections,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Notes for the editor only, e.g. \"Sample – not legal advice\" (decision 463)")
            List<String> notes) {

        static HouseRulesDraftResponse of(HouseRulesService.Draft draft) {
            return new HouseRulesDraftResponse(draft.form(), draft.sections(), draft.notes());
        }
    }

    @GetMapping
    @Operation(operationId = "getHouseRules", summary = "The versions of the house rules and the form")
    HouseRulesResponse get(@PathVariable long propertyId) {
        HouseRulesService.Overview overview = service.overview(propertyId);
        List<Version> versions = overview.versions();
        return new HouseRulesResponse(versions.stream()
                .map(v -> HouseRulesVersionResponse.of(v, v.id() == versions.getFirst().id())).toList(),
                overview.form());
    }

    @PostMapping("/proposal")
    @PreAuthorize(WRITE)
    @Operation(operationId = "proposeHouseRules",
            summary = "The sample text of the form with the property's details, by section, to edit")
    HouseRulesDraftResponse proposal(@PathVariable long propertyId,
            @Valid @RequestBody HouseRulesProposalRequest request) {
        return HouseRulesDraftResponse.of(service.proposal(propertyId, request.form()));
    }

    @GetMapping("/{versionId}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "getHouseRulesDraft",
            summary = "The form and text of a version, to revise it as a new version")
    HouseRulesDraftResponse draft(@PathVariable long propertyId, @PathVariable long versionId) {
        return HouseRulesDraftResponse.of(service.draft(propertyId, versionId));
    }

    @PostMapping(path = "/preview", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize(WRITE)
    @Operation(operationId = "previewHouseRules", summary = "The PDF of the form without storing it",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> preview(@PathVariable long propertyId, @Valid @RequestBody HouseRulesRequest request) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(service.preview(propertyId, request.form(), request.sections(), request.validFrom()));
    }

    @PostMapping
    @PreAuthorize(WRITE)
    @Operation(operationId = "createHouseRules",
            summary = "Store a new version as PDF and share it with the tenants instead of the previous one")
    ResponseEntity<HouseRulesVersionResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody HouseRulesRequest request) {
        Version version = service.create(propertyId, request.form(), request.sections(), request.validFrom());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/house-rules/"
                + version.id())).body(HouseRulesVersionResponse.of(version, true));
    }

    @DeleteMapping("/{versionId}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "deleteHouseRules",
            summary = "Delete the newest version; the previous one is current again")
    ResponseEntity<Void> delete(@PathVariable long propertyId, @PathVariable long versionId) {
        service.deleteNewest(propertyId, versionId);
        return ResponseEntity.noContent().build();
    }
}
