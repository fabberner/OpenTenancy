package org.opentenancy.portal;

import java.time.Instant;
import java.util.List;

import org.opentenancy.communication.ConfirmationKind;
import org.opentenancy.communication.Confirmations;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Documents the portal user is asked to confirm (requirement 185, decision 532); each opens the page of its personal
 * link, so the confirmation is the same as by email.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalConfirmationController {

    private final Confirmations confirmations;

    PortalConfirmationController(Confirmations confirmations) {
        this.confirmations = confirmations;
    }

    record PortalConfirmationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) ConfirmationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant sentAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant validUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The page of the confirmation link")
            String path) {

        @Override
        public String toString() {
            return "PortalConfirmationResponse[id=" + id + ", kind=" + kind + "]";
        }
    }

    @GetMapping("/confirmations")
    @Operation(operationId = "listPortalConfirmations", summary = "Open documents to confirm of the portal user")
    List<PortalConfirmationResponse> list(PortalAuthentication authentication) {
        return confirmations.openOf(authentication.contactId()).stream()
                .map(o -> new PortalConfirmationResponse(o.recipientId(), o.kind(), o.title(), o.sentAt(),
                        o.validUntil(), o.path()))
                .toList();
    }
}
