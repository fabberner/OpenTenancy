package org.opentenancy.templates;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateVariable;
import org.opentenancy.templates.LayoutTemplates.Part;
import org.opentenancy.templates.LetterLayout.LogoPosition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The letter layout (requirement 055): everyone reads it, administrators change it ({@code TEMPLATE_DESIGN},
 * decision 152). Own HTML and CSS are checked with the restricted template language (ADR-027).
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Templates")
class LetterLayoutController {

    private final LetterLayoutService service;

    LetterLayoutController(LetterLayoutService service) {
        this.service = service;
    }

    record LetterLayoutRequest(
            Long logoImageId,
            LogoPosition logoPosition,
            @Size(max = 200) String senderLine,
            @Schema(description = "Up to four columns of up to six lines") @Size(max = 4) List<List<String>> footerColumns,
            @Pattern(regexp = "#[0-9a-f]{6}") String accentColor,
            boolean foldMarks,
            boolean pageNumbers,
            @Schema(description = "Own HTML of the letterhead; empty: generated from the fields") String letterheadHtml,
            @Schema(description = "Own HTML of the header of following pages") String followHeaderHtml,
            @Schema(description = "Own HTML of the footer") String footerHtml,
            @Schema(description = "Additional CSS after the frame CSS") String css,
            @Schema(description = "Version of the stored layout; empty for the first save") Integer version) {

        LetterLayout layout() {
            return new LetterLayout(logoImageId, logoPosition, senderLine, footerColumns, accentColor, foldMarks,
                    pageNumbers, letterheadHtml, followHeaderHtml, footerHtml, css);
        }
    }

    record LetterLayoutResponse(
            Long logoImageId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LogoPosition logoPosition,
            String senderLine,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<List<String>> footerColumns,
            @Schema(requiredMode = RequiredMode.REQUIRED) String accentColor,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean foldMarks,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean pageNumbers,
            String letterheadHtml,
            String followHeaderHtml,
            String footerHtml,
            String css,
            @Schema(description = "Empty while the shipped layout is used") Integer version) {

        static LetterLayoutResponse of(LetterLayoutService.Loaded loaded) {
            LetterLayout l = loaded.layout();
            return new LetterLayoutResponse(l.logoImageId(), l.logoPosition(), l.senderLine(), l.footerColumns(),
                    l.accentColor(), l.foldMarks(), l.pageNumbers(), l.letterheadHtml(), l.followHeaderHtml(),
                    l.footerHtml(), l.css(), loaded.version());
        }
    }

    record ShippedLayoutResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String letterheadHtml,
            @Schema(requiredMode = RequiredMode.REQUIRED) String followHeaderHtml,
            @Schema(requiredMode = RequiredMode.REQUIRED) String footerHtml,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The frame CSS own CSS follows") String frameCss) {
    }

    record LayoutFindingsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> letterhead,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> followHeader,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> footer,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TemplateFinding> css) {

        static LayoutFindingsResponse of(Map<String, List<TemplateFinding>> f) {
            return new LayoutFindingsResponse(f.get("letterhead"), f.get("followHeader"), f.get("footer"),
                    f.get("css"));
        }
    }

    record LayoutPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The pages as PNG data URIs") List<String> pages) {

        @Override
        public String toString() {
            return "LayoutPreviewResponse[pages=" + pages.size() + "]";
        }
    }

    @GetMapping("/letter-layout")
    @Operation(operationId = "getLetterLayout", summary = "The letter layout of the organization")
    LetterLayoutResponse get() {
        return LetterLayoutResponse.of(service.get());
    }

    @GetMapping("/letter-layout/shipped")
    @Operation(operationId = "getShippedLetterLayout",
            summary = "The shipped HTML of letterhead, following header and footer, and the frame CSS")
    ShippedLayoutResponse shipped() {
        return new ShippedLayoutResponse(LayoutTemplates.shipped(Part.LETTERHEAD),
                LayoutTemplates.shipped(Part.FOLLOW_HEADER), LayoutTemplates.shipped(Part.FOOTER),
                LayoutTemplates.FRAME_CSS);
    }

    @GetMapping("/letter-layout/variables")
    @Operation(operationId = "listLetterLayoutVariables",
            summary = "The variables the HTML of the letter layout may use, for the editor")
    List<TemplateVariable> variables() {
        return service.variables();
    }

    @PutMapping("/letter-layout")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "saveLetterLayout", summary = "Save the letter layout",
            description = "Own HTML and CSS are checked; errors give 400 TEMPLATE_INVALID with the findings per part.")
    LetterLayoutResponse save(@Valid @RequestBody LetterLayoutRequest request) {
        return LetterLayoutResponse.of(service.save(request.layout(), request.version()));
    }

    @DeleteMapping("/letter-layout")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "resetLetterLayout", summary = "Back to the shipped layout; images stay")
    ResponseEntity<Void> reset(@RequestParam int version) {
        service.reset(version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/letter-layout/check")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "checkLetterLayout", summary = "Findings of the own HTML and CSS, nothing is saved")
    LayoutFindingsResponse check(@Valid @RequestBody LetterLayoutRequest request) {
        return LayoutFindingsResponse.of(service.check(request.layout()));
    }

    /** What the layout preview shows (requirement 217, L54). */
    enum PreviewSample {
        /** The sample letter of two pages. */
        LETTER,
        /** An approved dunning notice. */
        DUNNING_LETTER,
        /** A utility statement. */
        UTILITY_STATEMENT
    }

    record LayoutSampleResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Reference, level or year and date or "
                    + "property; no names") String label) {
    }

    @PostMapping("/letter-layout/preview")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "previewLetterLayout", summary = "A sample letter or a real record in the given layout, "
            + "as page images",
            description = "With sample DUNNING_LETTER or UTILITY_STATEMENT the letter of the record recordId is shown "
                    + "in the recipient's language (requirement 217); nothing is stored. Over the time limit 409 "
                    + "PREVIEW_TIMEOUT.")
    LayoutPreviewResponse preview(@Valid @RequestBody LetterLayoutRequest request,
            @RequestParam(defaultValue = "de") @NotNull String language,
            @RequestParam(defaultValue = "LETTER") PreviewSample sample,
            @RequestParam(required = false) Long recordId) {
        if (sample == PreviewSample.LETTER) {
            return new LayoutPreviewResponse(service.preview(request.layout(),
                    "en".equals(language) ? Locale.UK : Locale.GERMANY));
        }
        if (recordId == null) {
            throw new FieldValidationException("recordId", "NotNull");
        }
        return new LayoutPreviewResponse(service.preview(request.layout(),
                LayoutSampleSource.Kind.valueOf(sample.name()), recordId));
    }

    @GetMapping("/letter-layout/sample-records")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "listLetterLayoutSampleRecords",
            summary = "The 20 newest approved dunning notices or statements for the layout preview, without names")
    List<LayoutSampleResponse> sampleRecords(@RequestParam LayoutSampleSource.Kind kind) {
        return service.sampleRecords(kind).stream().map(s -> new LayoutSampleResponse(s.id(), s.label())).toList();
    }
}
