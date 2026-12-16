package org.opentenancy.notifications;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.notifications.NotificationRepository.Stored;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The bell and the notification preferences of staff (requirement 143): every user sees only their own notifications;
 * administrators set the organization's defaults.
 */
@RestController
@Tag(name = "Notifications")
class NotificationController {

    private final NotificationService service;

    NotificationController(NotificationService service) {
        this.service = service;
    }

    record NotificationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) NotificationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Table of the record, e.g. ticket")
            String recordTable,
            @Schema(requiredMode = RequiredMode.REQUIRED) long recordId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Ids and numbers for the text, e.g. number")
            Map<String, String> params,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            Instant readAt) {

        static NotificationResponse of(Stored n) {
            return new NotificationResponse(n.id(), n.kind(), n.recordTable(), n.recordId(), n.params(), n.createdAt(),
                    n.readAt());
        }
    }

    record UnreadResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int unread) {
    }

    record PreferenceResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) NotificationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) Delivery delivery) {
    }

    record PreferencesRequest(@NotNull @Valid List<@Valid PreferenceRequest> preferences) {
    }

    record PreferenceRequest(@NotNull NotificationKind kind, @NotNull Delivery delivery) {
    }

    @GetMapping(ApiPaths.BASE + "/notifications")
    @Operation(operationId = "listNotifications", summary = "The own notifications, newest first")
    PageResponse<NotificationResponse> list(UserAuthentication authentication, @Valid @ParameterObject PageQuery query,
            @RequestParam(defaultValue = "false") boolean unread, @RequestParam(required = false) NotificationKind kind) {
        return service.page(NotificationRepository.ofUser(authentication.userId()), unread, kind, query).map(NotificationResponse::of);
    }

    @GetMapping(ApiPaths.BASE + "/notifications/unread")
    @Operation(operationId = "countUnreadNotifications", summary = "The number of unread notifications for the bell")
    UnreadResponse unread(UserAuthentication authentication) {
        return new UnreadResponse(service.unread(NotificationRepository.ofUser(authentication.userId())));
    }

    @PostMapping(ApiPaths.BASE + "/notifications/{id}/read")
    @Operation(operationId = "markNotificationRead", summary = "Mark an own notification as read")
    ResponseEntity<Void> read(UserAuthentication authentication, @PathVariable long id) {
        service.markRead(NotificationRepository.ofUser(authentication.userId()), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/notifications/read")
    @Operation(operationId = "markAllNotificationsRead", summary = "Mark all own notifications as read")
    UnreadResponse readAll(UserAuthentication authentication) {
        service.markAllRead(NotificationRepository.ofUser(authentication.userId()));
        return new UnreadResponse(0);
    }

    @GetMapping(ApiPaths.BASE + "/me/notification-preferences")
    @Operation(operationId = "getNotificationPreferences",
            summary = "How the user gets each kind of notification by email (own choice, else the organization's)")
    List<PreferenceResponse> preferences(UserAuthentication authentication) {
        return responses(service.effective(authentication.userId()));
    }

    @PutMapping(ApiPaths.BASE + "/me/notification-preferences")
    @Operation(operationId = "setNotificationPreferences", summary = "Choose the email delivery per kind")
    List<PreferenceResponse> setPreferences(UserAuthentication authentication,
            @Valid @RequestBody PreferencesRequest request) {
        service.saveOwn(authentication.userId(), toMap(request));
        return responses(service.effective(authentication.userId()));
    }

    @GetMapping(ApiPaths.BASE + "/organization/notification-defaults")
    @Operation(operationId = "getNotificationDefaults", summary = "The organization's defaults for new choices")
    List<PreferenceResponse> defaults() {
        return responses(service.organizationDefaults());
    }

    @PutMapping(ApiPaths.BASE + "/organization/notification-defaults")
    @Operation(operationId = "setNotificationDefaults", summary = "Set the organization's defaults (administrators)")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    List<PreferenceResponse> setDefaults(@Valid @RequestBody PreferencesRequest request) {
        service.saveDefaults(toMap(request));
        return responses(service.organizationDefaults());
    }

    private static Map<NotificationKind, Delivery> toMap(PreferencesRequest request) {
        Map<NotificationKind, Delivery> map = new EnumMap<>(NotificationKind.class);
        request.preferences().stream().filter(p -> p.kind().staff()).forEach(p -> map.put(p.kind(), p.delivery()));
        return map;
    }

    private static List<PreferenceResponse> responses(Map<NotificationKind, Delivery> preferences) {
        return preferences.entrySet().stream().map(e -> new PreferenceResponse(e.getKey(), e.getValue())).toList();
    }
}
