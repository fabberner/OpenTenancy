package org.opentenancy.portal;

import java.util.List;

import org.opentenancy.documents.ProfilePictureImage;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Profile pictures of portal users (requirement 112, decisions 332-335, 342): the portal user sets or removes their
 * own; staff see them next to the contact and its requests. Portal users never see pictures of staff – staff answer
 * in the name of the organization (decision 342).
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Profile pictures")
class PortalPictureController {

    record PortalPictureVersionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Changes with every new picture")
            int version) {
    }

    record OwnPictureResponse(
            @Schema(description = "Version of the own picture; empty without picture") Integer version) {
    }

    private final PortalPictureRepository pictures;

    PortalPictureController(PortalPictureRepository pictures) {
        this.pictures = pictures;
    }

    @PutMapping(path = "/portal/me/picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "setPortalPicture",
            summary = "Set the own profile picture in the portal (JPEG, PNG, GIF or WebP up to 5 MB)")
    @Transactional
    OwnPictureResponse set(PortalAuthentication authentication, @RequestPart("file") MultipartFile file,
            @Parameter(description = "Left edge of the square in pixels; empty: centered")
            @RequestParam(required = false) Integer x,
            @Parameter(description = "Top edge of the square in pixels; empty: centered")
            @RequestParam(required = false) Integer y,
            @Parameter(description = "Side of the square in pixels; empty: the largest that fits")
            @RequestParam(required = false) Integer side) {
        return new OwnPictureResponse(pictures.save(authentication.portalAccountId(),
                ProfilePictureImage.fromUpload(file, x, y, side)));
    }

    @DeleteMapping("/portal/me/picture")
    @Operation(operationId = "deletePortalPicture", summary = "Remove the own profile picture in the portal")
    @Transactional
    ResponseEntity<Void> delete(PortalAuthentication authentication) {
        pictures.delete(authentication.portalAccountId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/portal/me/picture/version")
    @Operation(operationId = "getPortalPictureVersion", summary = "Whether the portal user has a picture")
    @Transactional(readOnly = true)
    OwnPictureResponse version(PortalAuthentication authentication) {
        return new OwnPictureResponse(pictures.ofAccount(authentication.portalAccountId())
                .map(PortalPictureRepository.Picture::version).orElse(null));
    }

    @GetMapping(path = "/portal/me/picture", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId = "getOwnPortalPicture", summary = "The own profile picture in the portal",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    @Transactional(readOnly = true)
    ResponseEntity<byte[]> own(PortalAuthentication authentication) {
        return pictures.ofAccount(authentication.portalAccountId())
                .map(p -> ProfilePictureImage.response(p.content(), p.version()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/portal-pictures")
    @Operation(operationId = "listPortalPictures", summary = "The contacts whose portal account has a picture")
    @Transactional(readOnly = true)
    List<PortalPictureVersionResponse> list() {
        return pictures.versions().stream()
                .map(p -> new PortalPictureVersionResponse(p.contactId(), p.version())).toList();
    }

    @GetMapping(path = "/contacts/{contactId}/portal-picture", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId = "getContactPortalPicture", summary = "The profile picture of the contact's portal account",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    @Transactional(readOnly = true)
    ResponseEntity<byte[]> ofContact(@PathVariable long contactId) {
        return pictures.ofContact(contactId)
                .map(p -> ProfilePictureImage.response(p.content(), p.version()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
