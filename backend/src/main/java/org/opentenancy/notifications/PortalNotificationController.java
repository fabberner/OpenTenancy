package org.opentenancy.notifications;

import org.opentenancy.notifications.NotificationController.NotificationResponse;
import org.opentenancy.notifications.NotificationController.UnreadResponse;
import org.opentenancy.portal.PortalAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jooq.Condition;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The bell of the portal (requirement 145): the portal user's own notifications only. */
@RestController
@Tag(name = "Portal")
class PortalNotificationController {

    private final NotificationService service;

    PortalNotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping(ApiPaths.BASE + "/portal/notifications")
    @Operation(operationId = "listPortalNotifications", summary = "The portal user's notifications, newest first")
    PageResponse<NotificationResponse> list(PortalAuthentication authentication,
            @Valid @ParameterObject PageQuery query, @RequestParam(defaultValue = "false") boolean unread) {
        return service.page(owner(authentication), unread, null, query).map(NotificationResponse::of);
    }

    @GetMapping(ApiPaths.BASE + "/portal/notifications/unread")
    @Operation(operationId = "countUnreadPortalNotifications", summary = "Unread notifications for the portal bell")
    UnreadResponse unread(PortalAuthentication authentication) {
        return new UnreadResponse(service.unread(owner(authentication)));
    }

    @PostMapping(ApiPaths.BASE + "/portal/notifications/{id}/read")
    @Operation(operationId = "markPortalNotificationRead", summary = "Mark an own notification as read")
    ResponseEntity<Void> read(PortalAuthentication authentication, @PathVariable long id) {
        service.markRead(owner(authentication), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/portal/notifications/read")
    @Operation(operationId = "markAllPortalNotificationsRead", summary = "Mark all own notifications as read")
    UnreadResponse readAll(PortalAuthentication authentication) {
        service.markAllRead(owner(authentication));
        return new UnreadResponse(0);
    }

    private static Condition owner(PortalAuthentication authentication) {
        return NotificationRepository.ofPortalAccount(authentication.portalAccountId());
    }
}
