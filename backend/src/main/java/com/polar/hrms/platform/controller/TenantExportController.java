package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.service.PlatformOffboardingService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** GAP-M2-04: tenant administrator self-export of the caller's own tenant data. */
@RestController
@RequestMapping("/api/v1/tenant")
public class TenantExportController {

    private final PlatformOffboardingService offboardingService;

    public TenantExportController(PlatformOffboardingService offboardingService) {
        this.offboardingService = offboardingService;
    }

    @PostMapping("/export")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public ResponseEntity<byte[]> exportOwnTenant(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        byte[] body = offboardingService.exportOwnTenant(principal);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("tenant-export.json", StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(body);
    }
}
