package org.opentenancy.portal;

import org.opentenancy.portal.PortalAccessService.Login;
import org.opentenancy.portal.PortalAccessService.Preview;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Redeeming a portal invitation or access code (requirement 027): for any logged-in person without staff access; the
 * login becomes the contact's portal account. Wrong codes are limited to five per login and hour.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal-access")
@Tag(name = "Portal access")
class PortalAccessController {

    private static final int MAX_EMAIL = 320;

    private final PortalAccessService service;

    PortalAccessController(PortalAccessService service) {
        this.service = service;
    }

    record PortalAccessRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The token of the invitation link or the access code of the letter")
            @NotBlank @Size(max = 100) String token) {

        @Override
        public String toString() {
            return "PortalAccessRequest[redacted]";
        }
    }

    record PortalAccessPreviewResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String organizationName) {

        static PortalAccessPreviewResponse of(Preview preview) {
            return new PortalAccessPreviewResponse(preview.organizationName());
        }
    }

    @PostMapping("/lookup")
    @Operation(operationId = "lookupPortalAccess",
            summary = "The organization of an invitation or access code, before redeeming it")
    PortalAccessPreviewResponse lookup(JwtAuthenticationToken authentication,
            @Valid @RequestBody PortalAccessRequest request, HttpServletRequest http) {
        return PortalAccessPreviewResponse.of(service.lookup(authentication.getToken().getSubject(),
                request.token(), http.getRemoteAddr()));
    }

    @PostMapping("/redemption")
    @Operation(operationId = "redeemPortalAccess",
            summary = "Link the login to the portal access of the invitation or access code")
    PortalAccessPreviewResponse redeem(JwtAuthenticationToken authentication,
            @Valid @RequestBody PortalAccessRequest request, HttpServletRequest http) {
        var token = authentication.getToken();
        String email = token.getClaimAsString("email");
        Login login = new Login(token.getSubject(),
                email == null || email.isBlank() || email.length() > MAX_EMAIL ? null : email.strip());
        return PortalAccessPreviewResponse.of(service.redeem(login, request.token(), http.getRemoteAddr()));
    }
}
