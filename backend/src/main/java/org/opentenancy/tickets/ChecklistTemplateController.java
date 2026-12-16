package org.opentenancy.tickets;

import java.net.URI;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.ChecklistTemplateRepository.ChecklistTemplate;
import org.opentenancy.tickets.ShippedChecklists.Point;
import org.opentenancy.tickets.ShippedChecklists.Section;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Settings › Checklists (requirement 179): read by all staff, edited with TEMPLATE_DESIGN (decision 494). */
@RestController
@Tag(name = "Site inspections")
class ChecklistTemplateController {

    private static final String PATH = ApiPaths.BASE + "/checklist-templates";

    private final ChecklistTemplateService service;

    ChecklistTemplateController(ChecklistTemplateService service) {
        this.service = service;
    }

    record ChecklistPointDto(@NotBlank @Size(max = 500) String text, @Size(max = 500) String hint) {

        Point point() {
            return new Point(text.strip(), hint == null || hint.isBlank() ? null : hint.strip());
        }
    }

    record ChecklistSectionDto(@NotBlank @Size(max = 200) String title,
            @NotNull @Size(max = 100) List<@Valid @NotNull ChecklistPointDto> points) {

        Section section() {
            return new Section(title.strip(), points.stream().map(ChecklistPointDto::point).toList());
        }

        static ChecklistSectionDto of(Section s) {
            return new ChecklistSectionDto(s.title(),
                    s.points().stream().map(p -> new ChecklistPointDto(p.text(), p.hint())).toList());
        }
    }

    record ChecklistTemplateRequest(
            @NotBlank @Size(max = 200) String name,
            @Schema(description = "de or en; fixed after creation") @Pattern(regexp = "de|en") String language,
            @NotNull @Size(min = 1, max = 50) List<@Valid @NotNull ChecklistSectionDto> sections,
            @Schema(description = "Required for updates") Integer version) {

        List<Section> sectionList() {
            return sections.stream().map(ChecklistSectionDto::section).toList();
        }
    }

    record ChecklistTemplateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Shipped with the application; can be reset")
            boolean shipped,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ChecklistSectionDto> sections,
            @Schema(requiredMode = RequiredMode.REQUIRED) int points,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ChecklistTemplateResponse of(ChecklistTemplate t) {
            return new ChecklistTemplateResponse(t.id(), t.name(), t.language(), t.shippedKey() != null,
                    t.sections().stream().map(ChecklistSectionDto::of).toList(), t.points(), t.version());
        }
    }

    record VersionRequest(@NotNull Integer version) {
    }

    @GetMapping(PATH)
    @Operation(operationId = "listChecklistTemplates", summary = "Checklist templates, shipped ones first")
    List<ChecklistTemplateResponse> list() {
        return service.list().stream().map(ChecklistTemplateResponse::of).toList();
    }

    @GetMapping(PATH + "/{id}")
    @Operation(operationId = "getChecklistTemplate", summary = "A checklist template with its sections and points")
    ChecklistTemplateResponse get(@PathVariable long id) {
        return ChecklistTemplateResponse.of(service.get(id));
    }

    @PostMapping(PATH)
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "createChecklistTemplate", summary = "Create an own checklist template (e.g. a copy)")
    ResponseEntity<ChecklistTemplateResponse> create(@Valid @RequestBody ChecklistTemplateRequest request) {
        long id = service.create(request.name().strip(), request.language() == null ? "de" : request.language(),
                request.sectionList());
        return ResponseEntity.created(URI.create(PATH + "/" + id)).body(ChecklistTemplateResponse.of(service.get(id)));
    }

    @PutMapping(PATH + "/{id}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "updateChecklistTemplate", summary = "Change name, sections and points")
    ChecklistTemplateResponse update(@PathVariable long id, @Valid @RequestBody ChecklistTemplateRequest request) {
        service.update(id, request.version() == null ? -1 : request.version(), request.name().strip(),
                request.sectionList());
        return ChecklistTemplateResponse.of(service.get(id));
    }

    @PostMapping(PATH + "/{id}/reset")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "resetChecklistTemplate", summary = "Set a shipped template back to the shipped points")
    ChecklistTemplateResponse reset(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        service.reset(id, request.version());
        return ChecklistTemplateResponse.of(service.get(id));
    }

    @DeleteMapping(PATH + "/{id}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "deleteChecklistTemplate", summary = "Delete an own template")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }
}
