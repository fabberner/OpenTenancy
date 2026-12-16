package org.opentenancy.communication;

import java.net.URI;
import java.util.List;

import org.opentenancy.communication.LetterTemplateRepository.LetterTemplate;
import org.opentenancy.communication.LetterTemplateRepository.TemplateData;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.template.TemplateFinding;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RestController;

/** Letter templates with placeholders (requirement 019, ADR-015). Everyone reads; ADMIN and MANAGER edit. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Letters")
class LetterTemplateController {

    private final LetterTemplateService service;

    LetterTemplateController(LetterTemplateService service) {
        this.service = service;
    }

    record LetterTemplateRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull TemplateCategory category,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 10000) String body,
            @Schema(description = "Inactive templates are not offered for new letters") Boolean active,
            @Schema(description = "Language of the letters: de (default) or en") @Pattern(regexp = "de|en")
            String language,
            @Schema(description = "Required for updates") Integer version) {

        TemplateData data() {
            return new TemplateData(name.strip(), category, subject.strip(), body.strip(),
                    active == null || active, language == null ? "de" : language);
        }
    }

    record LetterTemplateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "Set for shipped templates") String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) TemplateCategory category,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean shipped,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "de or en") String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static LetterTemplateResponse of(LetterTemplate t) {
            return new LetterTemplateResponse(t.id(), t.code(), t.name(), t.category(), t.subject(), t.body(),
                    t.active(), t.shipped(), t.language(), t.version());
        }
    }

    record PlaceholderResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) TemplateCategory category,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Keys like tenant.names, used as {{key}}")
            List<String> keys) {
    }

    record TemplateVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping("/letter-templates")
    @Operation(operationId = "listLetterTemplates", summary = "Shipped and own templates of the organization")
    List<LetterTemplateResponse> list() {
        return service.list().stream().map(LetterTemplateResponse::of).toList();
    }

    @GetMapping("/letter-templates/placeholders")
    @Operation(operationId = "listLetterPlaceholders", summary = "The placeholders each category offers")
    List<PlaceholderResponse> placeholders() {
        return java.util.Arrays.stream(TemplateCategory.values())
                .map(c -> new PlaceholderResponse(c, Placeholders.of(c))).toList();
    }

    record LetterTemplateCheckRequest(
            @NotNull TemplateCategory category,
            @Size(max = 200) String subject,
            @Size(max = 10000) String body) {
    }

    record LetterTemplateCheckResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> body) {
    }

    @PostMapping("/letter-templates/check")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "checkLetterTemplate", summary = "Findings of a letter text for the editor",
            description = "Unknown placeholders (errors), braces that are no placeholder and unpaired ** (warnings), "
                    + "each with line and column; nothing is saved.")
    LetterTemplateCheckResponse check(@Valid @RequestBody LetterTemplateCheckRequest request) {
        return new LetterTemplateCheckResponse(
                TemplateRenderer.findings(request.subject() == null ? "" : request.subject(), request.category()),
                TemplateRenderer.findings(request.body() == null ? "" : request.body(), request.category()));
    }

    @GetMapping("/letter-templates/{id}")
    @Operation(operationId = "getLetterTemplate", summary = "One template")
    LetterTemplateResponse get(@PathVariable long id) {
        return LetterTemplateResponse.of(service.get(id));
    }

    @PostMapping("/letter-templates")
    @PreAuthorize(Permissions.TEMPLATE_WRITE)
    @Operation(operationId = "createLetterTemplate", summary = "Add an own template")
    ResponseEntity<LetterTemplateResponse> create(@Valid @RequestBody LetterTemplateRequest request) {
        LetterTemplateResponse created = LetterTemplateResponse.of(service.create(request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/letter-templates/" + created.id()))
                .body(created);
    }

    @PutMapping("/letter-templates/{id}")
    @PreAuthorize(Permissions.TEMPLATE_WRITE)
    @Operation(operationId = "updateLetterTemplate",
            summary = "Change a template; unknown placeholders are rejected, shipped templates keep their category")
    LetterTemplateResponse update(@PathVariable long id, @Valid @RequestBody LetterTemplateRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return LetterTemplateResponse.of(service.update(id, request.version(), request.data()));
    }

    @PostMapping("/letter-templates/{id}/reset")
    @PreAuthorize(Permissions.TEMPLATE_WRITE)
    @Operation(operationId = "resetLetterTemplate", summary = "Restore the shipped text of a shipped template")
    LetterTemplateResponse reset(@PathVariable long id, @Valid @RequestBody TemplateVersionRequest request) {
        return LetterTemplateResponse.of(service.reset(id, request.version()));
    }

    record ShippedTemplateActiveRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean active) {
    }

    @PutMapping("/letter-templates/shipped/{code}/active")
    @PreAuthorize(Permissions.TEMPLATE_WRITE)
    @Operation(operationId = "setShippedLetterTemplateActive",
            summary = "Switch a shipped template on or off in all languages (setup assistant, requirement 222)")
    ResponseEntity<Void> setShippedActive(@PathVariable String code,
            @Valid @RequestBody ShippedTemplateActiveRequest request) {
        service.setShippedActive(code, request.active());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/letter-templates/{id}")
    @PreAuthorize(Permissions.TEMPLATE_WRITE)
    @Operation(operationId = "deleteLetterTemplate", summary = "Delete an own template")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }
}
