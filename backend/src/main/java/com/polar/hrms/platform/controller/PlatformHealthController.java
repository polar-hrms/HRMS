package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.service.PlatformHealthService;
import com.polar.hrms.security.PlatformRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformHealthController {

    private final PlatformHealthService healthService;

    public PlatformHealthController(PlatformHealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return healthService.health();
    }

    @GetMapping("/operations")
    public Map<String, Object> operations() {
        return healthService.health();
    }
}
