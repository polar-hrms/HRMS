package com.polar.hrms.privacy.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionDryRunResponse;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionPolicyUpdateRequest;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionSettingsResponse;
import com.polar.hrms.privacy.service.DataRetentionService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class RetentionController {

    private final DataRetentionService retentionService;

    public RetentionController(DataRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    @GetMapping("/tenant/settings/retention")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public RetentionSettingsResponse tenantSettings(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return retentionService.getTenantSettings(principal);
    }

    @PutMapping("/tenant/settings/retention")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public RetentionSettingsResponse updateTenantSettings(
            @Valid @RequestBody RetentionPolicyUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return retentionService.updateTenantSettings(request, principal);
    }

    @PostMapping("/tenant/settings/retention/dry-run")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public RetentionDryRunResponse dryRun(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return retentionService.dryRunTenant(principal);
    }

    @GetMapping("/platform/privacy/retention")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public RetentionSettingsResponse platformSettings(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return retentionService.getPlatformSettings(principal);
    }

    @PutMapping("/platform/privacy/retention")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public RetentionSettingsResponse updatePlatformSettings(
            @Valid @RequestBody RetentionPolicyUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return retentionService.updatePlatformSettings(request, principal);
    }
}
