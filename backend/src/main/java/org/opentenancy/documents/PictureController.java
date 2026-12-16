package org.opentenancy.documents;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.opentenancy.documents.PictureGallery.Picture;
import org.opentenancy.documents.PictureGallery.Source;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The picture gallery of properties and units and the thumbnails of pictures (requirement 049). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Documents")
class PictureController {

    @Schema(name = "Picture")
    record PictureResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Built-in type (EXTERIOR …) or an entry of the selection list") String pictureType,
            String caption,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Own picture of the property, or photo of a handover protocol or ticket")
            Source source,
            Long leaseId,
            Long protocolId,
            Long ticketId,
            String ticketTitle,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Upload time (UTC)") Instant createdAt,
            String createdBy,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Cover of the property or of its unit")
            boolean cover,
            @Schema(description = "The picture group (requirement 095); own pictures only") Long groupId,
            @Schema(description = "BEFORE, DURING or AFTER within the group") String phase,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static PictureResponse of(Picture p) {
            return new PictureResponse(p.id(), p.fileName(), p.pictureType(), p.caption(), p.unitId(), p.unitName(),
                    p.source(), p.leaseId(), p.protocolId(), p.ticketId(), p.ticketTitle(), p.createdAt(),
                    p.createdBy(), p.cover(), p.groupId(), p.phase(), p.version());
        }

        @Override
        public String toString() {
            return "PictureResponse[id=" + id + ", redacted]";
        }
    }

    private final PictureGallery gallery;
    private final DocumentService documents;

    PictureController(PictureGallery gallery, DocumentService documents) {
        this.gallery = gallery;
        this.documents = documents;
    }

    @GetMapping("/properties/{propertyId}/pictures")
    @Operation(operationId = "listPictures",
            summary = "Pictures of a property and its units, with handover and ticket photos, newest first")
    List<PictureResponse> list(@PathVariable long propertyId, @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String type) {
        return gallery.list(propertyId, unitId, type).stream().map(PictureResponse::of).toList();
    }

    @GetMapping(path = "/documents/{id}/thumbnail", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId = "getThumbnail", summary = "The thumbnail of a picture (JPEG, at most 480 px)",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> thumbnail(@PathVariable long id, UserAuthentication authentication) {
        byte[] thumbnail = documents.thumbnail(id, authentication.user().has(Permission.PERSONAL_DATA_READ));
        // A thumbnail never changes: the browser may keep it, but only for this user.
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(thumbnail);
    }
}
