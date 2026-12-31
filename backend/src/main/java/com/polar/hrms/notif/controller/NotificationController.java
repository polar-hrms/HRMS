package com.polar.hrms.notif.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.notif.dto.NotificationPreferencesDtos.PreferencesResponse;
import com.polar.hrms.notif.dto.NotificationPreferencesDtos.UpdatePreferencesRequest;
import com.polar.hrms.notif.dto.NotificationResponse;
import com.polar.hrms.notif.dto.UnreadCountResponse;
import com.polar.hrms.notif.service.NotificationInboxService;
import com.polar.hrms.notif.service.NotificationPreferencesService;
import jakarta.validation.Valid;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * In-app notification inbox for the authenticated tenant user. Tenant identity
 * comes only from the JWT claim; platform administrators have no tenant claim
 * and are rejected with 403 by the service layer.
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationInboxService inboxService;
    private final NotificationPreferencesService preferencesService;

    public NotificationController(
            NotificationInboxService inboxService,
            NotificationPreferencesService preferencesService) {
        this.inboxService = inboxService;
        this.preferencesService = preferencesService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public PageResponse<NotificationResponse> list(
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return inboxService.list(unreadOnly, page, size, principal);
    }

    @GetMapping("/unread-count")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public UnreadCountResponse unreadCount(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return inboxService.unreadCount(principal);
    }

    @PostMapping("/{notificationId}/read")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public NotificationResponse markRead(
            @PathVariable UUID notificationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return inboxService.markRead(notificationId, principal);
    }

    @PostMapping("/read-all")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public UnreadCountResponse markAllRead(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return inboxService.markAllRead(principal);
    }

    @GetMapping("/preferences")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public PreferencesResponse getPreferences(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return preferencesService.getSelf(principal);
    }

    @PutMapping("/preferences")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public PreferencesResponse updatePreferences(
            @Valid @RequestBody UpdatePreferencesRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return preferencesService.updateSelf(request, principal);
    }

    @GetMapping("/preferences/defaults")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PreferencesResponse getDefaultPreferences(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return preferencesService.getDefaults(principal);
    }

    @PutMapping("/preferences/defaults")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PreferencesResponse updateDefaultPreferences(
            @Valid @RequestBody UpdatePreferencesRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return preferencesService.updateDefaults(request, principal);
    }
}
