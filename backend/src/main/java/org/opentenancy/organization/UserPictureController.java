package org.opentenancy.organization;

import java.util.List;

import org.opentenancy.documents.ProfilePictureImage;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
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
import org.springframework.security.access.prepost.PreAuthorize;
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
 * Profile pictures of staff users (requirement 112, decisions 310, 332-335): each user sets or removes their own,
 * all staff of the organization see them, an ADMIN removes another user's picture.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Profile pictures")
class UserPictureController {

    record PictureVersionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long userId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Changes with every new picture")
            int version) {
    }

    private final UserPictureRepository pictures;

    UserPictureController(UserPictureRepository pictures) {
        this.pictures = pictures;
    }

    @PutMapping(path = "/me/picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "setMyPicture",
            summary = "Set the own profile picture (JPEG, PNG, GIF or WebP up to 5 MB), cut to the given square")
    @Transactional
    PictureVersionResponse set(UserAuthentication authentication, @RequestPart("file") MultipartFile file,
            @Parameter(description = "Left edge of the square in pixels; empty: centered")
            @RequestParam(required = false) Integer x,
            @Parameter(description = "Top edge of the square in pixels; empty: centered")
            @RequestParam(required = false) Integer y,
            @Parameter(description = "Side of the square in pixels; empty: the largest that fits")
            @RequestParam(required = false) Integer side) {
        long userId = authentication.user().userId();
        return new PictureVersionResponse(userId, pictures.save(userId, ProfilePictureImage.fromUpload(file, x, y, side)));
    }

    @DeleteMapping("/me/picture")
    @Operation(operationId = "deleteMyPicture", summary = "Remove the own profile picture")
    @Transactional
    ResponseEntity<Void> delete(UserAuthentication authentication) {
        pictures.delete(authentication.user().userId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/pictures")
    @Operation(operationId = "listUserPictures", summary = "The users of the organization that have a picture")
    @Transactional(readOnly = true)
    List<PictureVersionResponse> list() {
        return pictures.versions().stream().map(p -> new PictureVersionResponse(p.userId(), p.version())).toList();
    }

    @GetMapping(path = "/users/{id}/picture", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId = "getUserPicture", summary = "The profile picture of a user of the organization",
            responses = @ApiResponse(responseCode = "200",
                    content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                            schema = @Schema(type = "string", format = "binary"))))
    @Transactional(readOnly = true)
    ResponseEntity<byte[]> get(@PathVariable long id) {
        return pictures.find(id).map(p -> ProfilePictureImage.response(p.content(), p.version()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @DeleteMapping("/users/{id}/picture")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "deleteUserPicture", summary = "Remove the profile picture of a user (ADMIN)")
    @Transactional
    ResponseEntity<Void> deleteOther(@PathVariable long id) {
        if (!pictures.userExists(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        pictures.delete(id);
        return ResponseEntity.noContent().build();
    }
}
