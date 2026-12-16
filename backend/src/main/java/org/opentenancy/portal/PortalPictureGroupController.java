package org.opentenancy.portal;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.documents.PortalPictureGroups;
import org.opentenancy.documents.PortalPictureGroups.Owned;
import org.opentenancy.documents.PortalPictureGroups.PortalGroup;
import org.opentenancy.documents.PortalPictureGroups.PortalGroupPicture;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Picture groups shown to owners (requirement 095): of the properties and units the login currently owns. */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal/picture-groups")
@Tag(name = "Portal")
class PortalPictureGroupController {

    private final PortalScope scopes;
    private final PortalPictureGroups groups;
    private final Clock clock;

    PortalPictureGroupController(PortalScope scopes, PortalPictureGroups groups, Clock clock) {
        this.scopes = scopes;
        this.groups = groups;
        this.clock = clock;
    }

    record PortalGroupPictureResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            String caption,
            @Schema(description = "BEFORE, DURING or AFTER") String phase) {

        static PortalGroupPictureResponse of(PortalGroupPicture p) {
            return new PortalGroupPictureResponse(p.documentId(), p.caption(), p.phase());
        }

        @Override
        public String toString() {
            return "PortalGroupPictureResponse[id=" + documentId + ", redacted]";
        }
    }

    record PortalPictureGroupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dateFrom,
            LocalDate dateTo,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalGroupPictureResponse> pictures) {

        static PortalPictureGroupResponse of(PortalGroup g) {
            return new PortalPictureGroupResponse(g.id(), g.propertyId(), g.propertyName(), g.unitId(), g.unitName(),
                    g.title(), g.dateFrom(), g.dateTo(), g.description(),
                    g.pictures().stream().map(PortalGroupPictureResponse::of).toList());
        }

        @Override
        public String toString() {
            return "PortalPictureGroupResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping
    @Operation(operationId = "listPortalPictureGroups",
            summary = "Picture groups of the owned properties and units shown to owners, newest first")
    List<PortalPictureGroupResponse> list(PortalAuthentication authentication) {
        return groups.visibleTo(owned(authentication)).stream().map(PortalPictureGroupResponse::of).toList();
    }

    @GetMapping(path = "/{id}/pictures/{documentId}/thumbnail", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId = "getPortalGroupThumbnail", summary = "The thumbnail of a picture of a group",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> thumbnail(PortalAuthentication authentication, @PathVariable long id,
            @PathVariable long documentId) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(groups.thumbnail(id, documentId, owned(authentication)));
    }

    @GetMapping(path = "/{id}/pictures/{documentId}/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadPortalGroupPicture", summary = "A picture of a group",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> content(PortalAuthentication authentication, @PathVariable long id,
            @PathVariable long documentId) {
        SharedContent content = groups.picture(id, documentId, owned(authentication));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.mimeType()))
                .contentLength(content.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(content.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(content.stream()));
    }

    /** The current ownerships of the login; former owners see no groups. */
    private List<Owned> owned(PortalAuthentication authentication) {
        LocalDate today = LocalDate.now(clock);
        return scopes.of(authentication).ownerships().stream()
                .filter(o -> o.validTo() == null || !o.validTo().isBefore(today))
                .filter(o -> o.validFrom() == null || !o.validFrom().isAfter(today))
                .map(o -> new Owned(o.propertyId(), o.unitId())).toList();
    }
}
