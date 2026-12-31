package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.dto.PlatformSettingsDtos.PlatformSettingsResponse;
import com.polar.hrms.platform.dto.PlatformSettingsDtos.UpdatePlatformSettingsRequest;
import com.polar.hrms.platform.service.PlatformSettingsService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/settings")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformSettingsController {

    private final PlatformSettingsService settingsService;

    public PlatformSettingsController(PlatformSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public PlatformSettingsResponse getSettings() {
        return settingsService.getSettings();
    }

    @PutMapping
    public PlatformSettingsResponse updateSettings(
            @RequestBody UpdatePlatformSettingsRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return settingsService.updateSettings(request == null ? null : request.values(), principal);
    }
}
