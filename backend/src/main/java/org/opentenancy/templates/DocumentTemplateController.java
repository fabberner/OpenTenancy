package org.opentenancy.templates;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateVariable;
import org.opentenancy.templates.DocumentTemplateService.LanguageStatus;
import org.opentenancy.templates.DocumentTemplateService.Status;
import org.opentenancy.templates.DocumentTemplateService.Template;
import org.opentenancy.templates.DocumentTemplateService.TemplateSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

/**
 * Document templates (requirement 056): everyone reads them, administrators change and reset them
 * ({@code TEMPLATE_DESIGN}, decision 152).
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Templates")
class DocumentTemplateController {

    private final DocumentTemplateService service;
    private final DocumentTemplates templates;

    DocumentTemplateController(DocumentTemplateService service, DocumentTemplates templates) {
        this.service = service;
        this.templates = templates;
    }

    record LanguageStatusResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            OffsetDateTime updatedAt,
            String updatedBy,
            Integer version) {

        static LanguageStatusResponse of(LanguageStatus s) {
            return new LanguageStatusResponse(s.language(), s.status(), s.updatedAt(), s.updatedBy(), s.version());
        }
    }

    record DocumentTemplateSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentType.Group group,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Variables the template must use")
            List<String> required,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LanguageStatusResponse> languages) {

        static DocumentTemplateSummaryResponse of(TemplateSummary s) {
            return new DocumentTemplateSummaryResponse(s.type(), s.type().group(), s.type().required(),
                    s.languages().stream().map(LanguageStatusResponse::of).toList());
        }
    }

    record DocumentTemplateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "An own copy instead of the shipped template")
            boolean own,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(description = "Version of the own copy") Integer version) {

        static DocumentTemplateResponse of(Template t) {
            return new DocumentTemplateResponse(t.type(), t.language(), t.body(), t.own(), t.status(), t.version());
        }
    }

    record ShippedTemplateResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String body) {
    }

    record DocumentTemplateRequest(
            @NotBlank @Size(max = 200_000) String body,
            @Schema(description = "Version of the own copy; empty for the first own copy") Integer version) {

        @Override
        public String toString() {
            return "DocumentTemplateRequest[length=" + (body == null ? 0 : body.length()) + "]";
        }
    }

    record DocumentTemplateCheckRequest(@NotBlank @Size(max = 200_000) String body) {
    }

    record DocumentTemplatePreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The pages as PNG data URIs (documents)")
            List<String> pages,
            @Schema(description = "Subject (emails)") String subject,
            @Schema(description = "Plain text (emails)") String text) {

        @Override
        public String toString() {
            return "DocumentTemplatePreviewResponse[pages=" + pages.size() + "]";
        }
    }

    @GetMapping("/document-templates")
    @Operation(operationId = "listDocumentTemplates", summary = "The document templates with their status per language")
    List<DocumentTemplateSummaryResponse> list() {
        return service.list().stream().map(DocumentTemplateSummaryResponse::of).toList();
    }

    @GetMapping("/document-templates/{type}/{language}")
    @Operation(operationId = "getDocumentTemplate", summary = "The template in use: the own copy or the shipped one")
    DocumentTemplateResponse get(@PathVariable DocumentType type, @PathVariable String language) {
        return DocumentTemplateResponse.of(service.get(type, language));
    }

    @GetMapping("/document-templates/{type}/shipped")
    @Operation(operationId = "getShippedDocumentTemplate", summary = "The shipped template, e.g. for the comparison")
    ShippedTemplateResponse shipped(@PathVariable DocumentType type) {
        return new ShippedTemplateResponse(templates.shipped(type));
    }

    @GetMapping("/document-templates/{type}/variables")
    @Operation(operationId = "listDocumentTemplateVariables", summary = "The variables the template may use")
    List<TemplateVariable> variables(@PathVariable DocumentType type) {
        return templates.variables(type);
    }

    @PutMapping("/document-templates/{type}/{language}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "saveDocumentTemplate", summary = "Save an own copy of the template",
            description = "Errors give 400 TEMPLATE_INVALID with the findings (part \"body\").")
    DocumentTemplateResponse save(@PathVariable DocumentType type, @PathVariable String language,
            @Valid @RequestBody DocumentTemplateRequest request) {
        return DocumentTemplateResponse.of(service.save(type, language, request.body(), request.version()));
    }

    @DeleteMapping("/document-templates/{type}/{language}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "resetDocumentTemplate", summary = "Back to the shipped template")
    ResponseEntity<Void> reset(@PathVariable DocumentType type, @PathVariable String language,
            @RequestParam int version) {
        service.reset(type, language, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/document-templates/{type}/check")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "checkDocumentTemplate", summary = "Findings of a template source; nothing is saved")
    List<TemplateFinding> check(@PathVariable DocumentType type,
            @Valid @RequestBody DocumentTemplateCheckRequest request) {
        return service.check(type, request.body());
    }

    @PostMapping("/document-templates/{type}/preview")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "previewDocumentTemplate",
            summary = "The document with example data in the letter layout as page images, or an email's subject and text")
    DocumentTemplatePreviewResponse preview(@PathVariable DocumentType type,
            @RequestParam(defaultValue = "de") String language,
            @Valid @RequestBody DocumentTemplateCheckRequest request) {
        DocumentTemplateService.Preview preview = service.preview(type, request.body(),
                "en".equals(language) ? Locale.UK : Locale.GERMANY);
        return new DocumentTemplatePreviewResponse(preview.pages(), preview.subject(), preview.text());
    }
}
