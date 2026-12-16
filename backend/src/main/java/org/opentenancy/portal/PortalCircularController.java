package org.opentenancy.portal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.communication.PortalCirculars;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Notices of the management in the portal (requirement 178): circulars sent to the portal user, current ones on the
 * start page, and the read status the management sees.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalCircularController {

    private final PortalScope scopes;
    private final PortalCirculars circulars;

    PortalCircularController(PortalScope scopes, PortalCirculars circulars) {
        this.scopes = scopes;
        this.circulars = circulars;
    }

    record PortalCircularResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Paragraphs; **bold** marks bold text")
            String body,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleTo,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Within its display period")
            boolean current,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant publishedAt,
            Instant readAt) {

        @Override
        public String toString() {
            return "PortalCircularResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping("/circulars")
    @Operation(operationId = "listPortalCirculars", summary = "Notices of the management, newest first")
    List<PortalCircularResponse> list(PortalAuthentication authentication) {
        return circulars.of(scopes.of(authentication).portalAccountId()).stream()
                .map(n -> new PortalCircularResponse(n.id(), n.subject(), n.body(), n.propertyName(),
                        n.visibleFrom(), n.visibleTo(), n.current(), n.publishedAt(), n.readAt()))
                .toList();
    }

    @PostMapping("/circulars/{id}/read")
    @Operation(operationId = "markPortalCircularRead", summary = "Mark a notice as read")
    ResponseEntity<Void> read(PortalAuthentication authentication, @PathVariable long id) {
        circulars.markRead(scopes.of(authentication).portalAccountId(), id);
        return ResponseEntity.noContent().build();
    }
}
