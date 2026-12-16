package org.opentenancy.portal;

import java.time.Instant;

import org.opentenancy.portal.PortalAccessRepository.Kind;
import org.opentenancy.portal.PortalAccessService.CreatedCode;
import org.opentenancy.portal.PortalAccessService.PortalStatus;
import org.opentenancy.portal.PortalAccountRepository.Deactivation;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Portal access of a contact for staff (requirement 027, decision 90): every role sees the status; PORTAL_INVITE
 * invites and creates access codes, PORTAL_ADMIN deactivates.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/contacts/{contactId}/portal")
@Tag(name = "Portal access")
class PortalAdminController {

    private final PortalAccessService service;

    PortalAdminController(PortalAccessService service) {
        this.service = service;
    }

    enum PortalAccountStatus {
        NONE,
        ACTIVE,
        DEACTIVATED
    }

    record PortalStatusResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) PortalAccountStatus status,
            Instant activatedAt,
            Instant lastLoginAt,
            Instant deactivatedAt,
            @Schema(description = "STAFF or AUTOMATIC (6 months after the last lease or ownership ended)")
            Deactivation deactivation,
            @Schema(description = "Version of the account, for deactivating") Integer version,
            @Schema(description = "Kind of the open invitation or access code, if any") Kind openAccessKind,
            Instant openAccessExpiresAt) {

        static PortalStatusResponse of(PortalStatus s) {
            var a = s.account();
            var open = s.openAccess();
            return new PortalStatusResponse(
                    a == null ? PortalAccountStatus.NONE : PortalAccountStatus.valueOf(a.status().name()),
                    a == null ? null : a.activatedAt(), a == null ? null : a.lastLoginAt(),
                    a == null ? null : a.deactivatedAt(), a == null ? null : a.deactivation(),
                    a == null ? null : a.version(), open == null ? null : open.kind(),
                    open == null ? null : open.expiresAt());
        }
    }

    record AccessCodeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Shown once, e.g. PM-7K4Q-9XWD") String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant expiresAt) {

        static AccessCodeResponse of(CreatedCode code) {
            return new AccessCodeResponse(code.code(), code.expiresAt());
        }

        @Override
        public String toString() {
            return "AccessCodeResponse[redacted]";
        }
    }

    record DeactivationRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping
    @Operation(operationId = "getContactPortalStatus", summary = "Portal account and open invitation of the contact")
    PortalStatusResponse status(@PathVariable long contactId) {
        return PortalStatusResponse.of(service.status(contactId));
    }

    @PostMapping("/invitation")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "inviteContactToPortal",
            summary = "Invite the contact to the portal by email (link valid 30 days)")
    PortalStatusResponse invite(@PathVariable long contactId) {
        return PortalStatusResponse.of(service.invite(contactId));
    }

    @PostMapping("/access-code")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "createPortalAccessCode",
            summary = "Create an access code for a letter (valid 90 days); earlier codes stop working")
    ResponseEntity<AccessCodeResponse> code(@PathVariable long contactId) {
        return ResponseEntity.status(201).body(AccessCodeResponse.of(service.createCode(contactId)));
    }

    @PostMapping("/deactivation")
    @PreAuthorize(Permissions.PORTAL_ADMIN)
    @Operation(operationId = "deactivatePortalAccount", summary = "Deactivate the contact's portal account")
    PortalStatusResponse deactivate(@PathVariable long contactId, @Valid @RequestBody DeactivationRequest request) {
        return PortalStatusResponse.of(service.deactivate(contactId, request.version()));
    }
}
