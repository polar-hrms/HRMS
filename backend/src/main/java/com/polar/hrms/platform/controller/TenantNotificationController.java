package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.dto.TenantNotificationDtos.TenantNotificationTemplateRequest;
import com.polar.hrms.platform.dto.TenantNotificationDtos.TenantNotificationTemplateResponse;
import com.polar.hrms.platform.service.TenantNotificationService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-admin notification template overrides. The controller never accepts a
 * tenant id; the JWT principal is the only tenant source.
 */
@RestController
@RequestMapping("/api/v1/tenant/notifications/templates")
public class TenantNotificationController {

    private final TenantNotificationService notificationService;

    public TenantNotificationController(TenantNotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TENANT_NOTIFICATION_READ')")
    public List<TenantNotificationTemplateResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return notificationService.list(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_NOTIFICATION_WRITE')")
    public TenantNotificationTemplateResponse create(
            @Valid @RequestBody TenantNotificationTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return notificationService.save(request.sysTemplateId(), request, principal);
    }

    @PutMapping("/{sysTemplateId}")
    @PreAuthorize("hasAuthority('TENANT_NOTIFICATION_WRITE')")
    public TenantNotificationTemplateResponse update(
            @PathVariable UUID sysTemplateId,
            @Valid @RequestBody TenantNotificationTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return notificationService.save(sysTemplateId, request, principal);
    }
}
