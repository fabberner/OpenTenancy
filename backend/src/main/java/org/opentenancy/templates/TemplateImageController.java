package org.opentenancy.templates;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.templates.TemplateImageRepository.ImageInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.CacheControl;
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

/** The image library of the organization (requirement 055, decision 155): logo, signature and other images. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Templates")
class TemplateImageController {

    private final LetterLayoutService service;

    TemplateImageController(LetterLayoutService service) {
        this.service = service;
    }

    record TemplateImageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Used in templates as ${images.<name>}")
            String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mediaType,
            @Schema(requiredMode = RequiredMode.REQUIRED) int width,
            @Schema(requiredMode = RequiredMode.REQUIRED) int height,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Bytes") int size,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static TemplateImageResponse of(ImageInfo i) {
            return new TemplateImageResponse(i.id(), i.name(), i.mediaType(), i.width(), i.height(), i.size(),
                    i.version());
        }
    }

    record TemplateImageRenameRequest(@NotBlank String name, @NotNull Integer version) {
    }

    @GetMapping("/template-images")
    @Operation(operationId = "listTemplateImages", summary = "The images of the image library")
    List<TemplateImageResponse> list() {
        return service.images().stream().map(TemplateImageResponse::of).toList();
    }

    @PostMapping(path = "/template-images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "uploadTemplateImage",
            summary = "Add a PNG or JPEG image (at most 1 MB); metadata is removed")
    ResponseEntity<TemplateImageResponse> upload(@RequestParam String name, @RequestPart("file") MultipartFile file) {
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        TemplateImageResponse created = TemplateImageResponse.of(service.upload(name, bytes));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/template-images/" + created.id())).body(created);
    }

    @PutMapping("/template-images/{id}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "renameTemplateImage",
            summary = "Rename an image; refused while own HTML or CSS uses its name")
    TemplateImageResponse rename(@PathVariable long id, @Valid @RequestBody TemplateImageRenameRequest request) {
        return TemplateImageResponse.of(service.rename(id, request.version(), request.name()));
    }

    @DeleteMapping("/template-images/{id}")
    @PreAuthorize(Permissions.TEMPLATE_DESIGN)
    @Operation(operationId = "deleteTemplateImage", summary = "Delete an image that no template uses")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/template-images/{id}/content")
    @Operation(operationId = "getTemplateImageContent", summary = "The image file (PNG or JPEG)",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> content(@PathVariable long id) {
        TemplateImageRepository.Image image = service.content(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.mediaType()))
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(image.content());
    }
}
