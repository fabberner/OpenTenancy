package org.opentenancy.organization;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.opentenancy.communication.EmailDeliveries;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.organization.AppUserRepository.UserAccount;
import org.opentenancy.organization.AppUserRepository.UserStatus;
import org.opentenancy.organization.InvitationRepository.Invitation;
import org.opentenancy.organization.InvitationService.Login;
import org.opentenancy.organization.InvitationService.Preview;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.validation.EmailAddress;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * User administration (requirement 022): users with roles and status, and invitations. Everything except looking up
 * and accepting an invitation is for administrators; those two are open to every logged-in person, because the
 * invited person has no organization yet. The invitation token travels in the request body, never in a URL, so it
 * does not appear in access logs.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "User administration")
class UserAccountController {

    private static final int MAX_EMAIL = 320;
    private static final int MAX_NAME = 200;

    private final UserAdministrationService administration;
    private final InvitationService invitations;
    private final EmailDeliveries deliveries;

    UserAccountController(UserAdministrationService administration, InvitationService invitations,
            EmailDeliveries deliveries) {
        this.administration = administration;
        this.invitations = invitations;
        this.deliveries = deliveries;
    }

    record UserAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "Empty until the user has opened the application once") String displayName,
            String email,
            @Schema(requiredMode = RequiredMode.REQUIRED) UserStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) Set<Role> roles,
            Instant lastLoginAt,
            @Schema(description = "UI language chosen by the user (de, en); empty: the organization's (requirement 087)")
            String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static UserAccountResponse of(UserAccount a) {
            return new UserAccountResponse(a.id(), a.displayName(), a.email(), a.status(), a.roles(),
                    a.lastLoginAt(), a.language(), a.version());
        }

        @Override
        public String toString() {
            return "UserAccountResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record RolesRequest(
            @NotEmpty @Schema(requiredMode = RequiredMode.REQUIRED) Set<@NotNull Role> roles,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Integer version) {
    }

    record VersionRequest(@NotNull @Schema(requiredMode = RequiredMode.REQUIRED) Integer version) {
    }

    record InvitationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String email,
            @Schema(requiredMode = RequiredMode.REQUIRED) Set<Role> roles,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant expiresAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The latest email with the link failed")
            boolean undelivered) {

        static InvitationResponse of(Invitation i, Set<Long> undelivered) {
            return new InvitationResponse(i.id(), i.email(), i.roles(), i.expiresAt(), i.createdAt(),
                    undelivered.contains(i.id()));
        }

        @Override
        public String toString() {
            return "InvitationResponse[id=" + id + ", redacted]";
        }
    }

    record InvitationRequest(
            @NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = MAX_EMAIL) @Schema(requiredMode = RequiredMode.REQUIRED) String email,
            @NotEmpty @Schema(requiredMode = RequiredMode.REQUIRED) Set<@NotNull Role> roles) {

        @Override
        public String toString() {
            return "InvitationRequest[roles=" + roles + ", redacted]";
        }
    }

    record TokenRequest(@NotBlank @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String token) {

        @Override
        public String toString() {
            return "TokenRequest[redacted]";
        }
    }

    record InvitationPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String organizationName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Set<Role> roles) {

        static InvitationPreviewResponse of(Preview p) {
            return new InvitationPreviewResponse(p.organizationName(), p.roles());
        }
    }

    @GetMapping("/user-accounts")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "listUserAccounts", summary = "Users with email, roles and status (ADMIN)")
    List<UserAccountResponse> accounts() {
        return administration.accounts().stream().map(UserAccountResponse::of).toList();
    }

    @PutMapping("/user-accounts/{id}/roles")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "changeUserRoles", summary = "Replace the roles of a user (ADMIN)")
    UserAccountResponse changeRoles(@PathVariable long id, @Valid @RequestBody RolesRequest request) {
        return UserAccountResponse.of(administration.changeRoles(id, Set.copyOf(request.roles()), request.version()));
    }

    @PostMapping("/user-accounts/{id}/deactivation")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "deactivateUser", summary = "Deactivate a user; they lose access at once (ADMIN)")
    UserAccountResponse deactivate(UserAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody VersionRequest request) {
        return UserAccountResponse.of(administration.deactivate(authentication.userId(), id, request.version()));
    }

    @PostMapping("/user-accounts/{id}/reactivation")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "reactivateUser", summary = "Reactivate a deactivated user (ADMIN)")
    UserAccountResponse reactivate(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return UserAccountResponse.of(administration.reactivate(id, request.version()));
    }

    @GetMapping("/invitations")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "listInvitations", summary = "Open invitations, also expired ones (ADMIN)")
    List<InvitationResponse> invitations() {
        List<Invitation> open = invitations.open();
        Set<Long> undelivered = deliveries.undelivered(EmailSource.INVITATION,
                open.stream().map(Invitation::id).toList());
        return open.stream().map(i -> InvitationResponse.of(i, undelivered)).toList();
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "createInvitation", summary = "Invite a colleague by email (ADMIN)")
    InvitationResponse invite(@Valid @RequestBody InvitationRequest request) {
        return InvitationResponse.of(invitations.invite(request.email(), Set.copyOf(request.roles())), Set.of());
    }

    @PostMapping("/invitations/{id}/resending")
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "resendInvitation", summary = "Send an open invitation again with a new link (ADMIN)")
    InvitationResponse resend(@PathVariable long id) {
        return InvitationResponse.of(invitations.resend(id), Set.of());
    }

    @PostMapping("/invitations/{id}/withdrawal")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(Permissions.USER_ADMIN)
    @Operation(operationId = "withdrawInvitation", summary = "Withdraw an open invitation (ADMIN)")
    void withdraw(@PathVariable long id) {
        invitations.withdraw(id);
    }

    @PostMapping("/invitations/lookup")
    @Operation(operationId = "lookupInvitation",
            summary = "Organization and roles of an invitation, for the invited person before accepting")
    InvitationPreviewResponse lookup(@Valid @RequestBody TokenRequest request) {
        return InvitationPreviewResponse.of(invitations.lookup(request.token()));
    }

    @PostMapping("/invitations/acceptance")
    @Operation(operationId = "acceptInvitation", summary = "Join the organization of the invitation")
    InvitationPreviewResponse accept(JwtAuthenticationToken authentication, @Valid @RequestBody TokenRequest request) {
        var token = authentication.getToken();
        Login login = new Login(token.getSubject(), claim(token.getClaimAsString("name"), MAX_NAME),
                claim(token.getClaimAsString("email"), MAX_EMAIL),
                Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified")));
        return InvitationPreviewResponse.of(invitations.accept(request.token(), login));
    }

    private static String claim(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }
}
