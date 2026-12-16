package org.opentenancy.organization;

import java.util.Set;

import org.opentenancy.organization.UserAccountController.UserAccountResponse;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.validation.EmailAddress;
import org.opentenancy.shared.validation.PersonName;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Local users of the desktop app (requirement 100, ADR-041): administrators create users with a first password and
 * set new passwords; every user changes their own password. On a server, users are invited and Keycloak holds the
 * passwords, so these operations answer 409 {@code LOCAL_LOGIN_ONLY}.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "User administration")
class LocalUserController {

    static final int MIN_PASSWORD = 10;
    static final int MAX_PASSWORD = 128;

    private final LocalLogins logins;
    private final AppUserRepository users;

    LocalUserController(LocalLogins logins, AppUserRepository users) {
        this.logins = logins;
        this.users = users;
    }

    record LocalUserRequest(
            @NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 254) @Schema(requiredMode = RequiredMode.REQUIRED) String email,
            @NotBlank @PersonName @Size(max = 200) @Schema(requiredMode = RequiredMode.REQUIRED) String displayName,
            @NotEmpty @Schema(requiredMode = RequiredMode.REQUIRED) Set<@NotNull Role> roles,
            @NotBlank @Size(min = MIN_PASSWORD, max = MAX_PASSWORD) @Schema(requiredMode = RequiredMode.REQUIRED) String password) {

        @Override
        public String toString() {
            return "LocalUserRequest[roles=" + roles + ", redacted]";
        }
    }

    record PasswordRequest(
            @NotBlank @Size(min = MIN_PASSWORD, max = MAX_PASSWORD) @Schema(requiredMode = RequiredMode.REQUIRED) String password) {

        @Override
        public String toString() {
            return "PasswordRequest[redacted]";
        }
    }

    record OwnPasswordRequest(
            @NotBlank @Size(max = MAX_PASSWORD) @Schema(requiredMode = RequiredMode.REQUIRED) String currentPassword,
            @NotBlank @Size(min = MIN_PASSWORD, max = MAX_PASSWORD) @Schema(requiredMode = RequiredMode.REQUIRED) String newPassword) {

        @Override
        public String toString() {
            return "OwnPasswordRequest[redacted]";
        }
    }

    @PostMapping("/local-users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "createLocalUser", summary = "Create a user with a first password (desktop app, ADMIN)")
    UserAccountResponse create(@Valid @RequestBody LocalUserRequest request) {
        long id = logins.createUser(request.email(), request.displayName(), Set.copyOf(request.roles()),
                request.password());
        return UserAccountResponse.of(users.findAccount(id).orElseThrow());
    }

    @PutMapping("/local-users/{id}/password")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "resetLocalPassword",
            summary = "Set a new password for a user and unlock the login (desktop app, ADMIN)")
    ResponseEntity<Void> resetPassword(@PathVariable long id, @Valid @RequestBody PasswordRequest request) {
        logins.resetPassword(id, request.password());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me/password")
    @Operation(operationId = "changeOwnPassword", summary = "Change the own password (desktop app)")
    ResponseEntity<Void> changeOwnPassword(@Valid @RequestBody OwnPasswordRequest request,
            UserAuthentication authentication) {
        logins.changeOwnPassword(authentication.userId(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }
}
