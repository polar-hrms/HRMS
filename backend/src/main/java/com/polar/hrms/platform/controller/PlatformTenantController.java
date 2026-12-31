package com.polar.hrms.platform.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.platform.dto.OffboardingDtos.OffboardRequest;
import com.polar.hrms.platform.dto.OffboardingDtos.TenantOffboardingResponse;
import com.polar.hrms.platform.dto.PlatformTenantSummary;
import com.polar.hrms.platform.dto.TenantStatusHistoryResponse;
import com.polar.hrms.platform.dto.TenantStatusUpdateRequest;
import com.polar.hrms.platform.service.PlatformOffboardingService;
import com.polar.hrms.platform.service.PlatformTenantService;
import com.polar.hrms.platform.service.PlatformSubscriptionService;
import java.util.LinkedHashMap;
import java.util.Map;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import java.nio.charset.StandardCharsets;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform/tenants")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformTenantController {

    private static final int MAX_PAGE_SIZE = 100;

    private final PlatformTenantService platformTenantService;
    private final PlatformOffboardingService offboardingService;
    private final PlatformSubscriptionService subscriptionService;

    public PlatformTenantController(
            PlatformTenantService platformTenantService,
            PlatformOffboardingService offboardingService,
            PlatformSubscriptionService subscriptionService) {
        this.platformTenantService = platformTenantService;
        this.offboardingService = offboardingService;
        this.subscriptionService = subscriptionService;
    }

    @GetMapping
    public PageResponse<PlatformTenantSummary> listTenants(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Short status,
            @RequestParam(required = false) String planCode) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageResponse.from(platformTenantService.listTenants(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "createdAt")),
                q, status, planCode));
    }

    @GetMapping("/{tenantId}")
    public Map<String, Object> tenant360(@PathVariable UUID tenantId) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("tenant", platformTenantService.getTenant(tenantId));
        response.put("subscription", subscriptionService.getTenantSubscription(tenantId));
        response.put("usage", subscriptionService.getTenantUsage(tenantId));
        response.put("offboarding", offboardingService.listOffboarding(tenantId));
        return response;
    }

    @GetMapping("/{tenantId}/status-history")
    public List<TenantStatusHistoryResponse> statusHistory(@PathVariable UUID tenantId) {
        return platformTenantService.statusHistory(tenantId);
    }

    @PatchMapping("/{tenantId}/status")
    public PlatformTenantSummary updateStatus(
            @PathVariable UUID tenantId,
            @Valid @RequestBody TenantStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return switch (request.status()) {
            case "SUSPENDED" -> platformTenantService.suspendTenant(
                    tenantId, request.reason(), principal.userId());
            case "ACTIVE" -> platformTenantService.activateTenant(
                    tenantId, request.reason(), principal.userId());
            default -> throw new IllegalArgumentException("Unsupported tenant status");
        };
    }

    @PostMapping("/{tenantId}/offboard")
    @ResponseStatus(HttpStatus.CREATED)
    public TenantOffboardingResponse offboard(
            @PathVariable UUID tenantId,
            @Valid @RequestBody OffboardRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return offboardingService.scheduleOffboard(tenantId, request, principal.userId());
    }

    @GetMapping("/{tenantId}/offboarding")
    public List<TenantOffboardingResponse> offboarding(@PathVariable UUID tenantId) {
        return offboardingService.listOffboarding(tenantId);
    }

    @PostMapping("/{tenantId}/offboarding/archive")
    public TenantOffboardingResponse archive(@PathVariable UUID tenantId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return offboardingService.archive(tenantId, principal.userId());
    }

    @PostMapping("/{tenantId}/offboarding/purge")
    public TenantOffboardingResponse purge(@PathVariable UUID tenantId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return offboardingService.purge(tenantId, principal.userId());
    }

    @GetMapping("/{tenantId}/export")
    public ResponseEntity<byte[]> exportTenant(
            @PathVariable UUID tenantId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        byte[] body = offboardingService.exportTenant(tenantId, principal.userId());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("tenant-" + tenantId + "-manifest.json",
                                        StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(body);
    }
}
