package com.polar.hrms.platform.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.AssignSubscriptionRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.FeatureRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.FeatureResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanChangeRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.SubscriptionHistoryResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.UsageResponse;
import com.polar.hrms.platform.service.PlatformSubscriptionService;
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
import java.util.Map;
import java.util.UUID;

/**
 * PLATFORM_ADMIN subscription catalog, tenant subscription assignment and
 * billing overview. Every endpoint requires the PLATFORM_ADMIN role.
 */
@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformSubscriptionController {

    private final PlatformSubscriptionService subscriptionService;

    public PlatformSubscriptionController(PlatformSubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    // ------------------------------------------------------------------
    // Plans
    // ------------------------------------------------------------------

    @GetMapping("/subscription-plans")
    public List<PlanResponse> listPlans() {
        return subscriptionService.listPlans();
    }

    @GetMapping("/subscription-plans/{planId}")
    public PlanResponse getPlan(@PathVariable UUID planId) {
        return subscriptionService.getPlan(planId);
    }

    @PostMapping("/subscription-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse createPlan(
            @Valid @RequestBody PlanRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.createPlan(request, principal.userId());
    }

    @PutMapping("/subscription-plans/{planId}")
    public PlanResponse updatePlan(
            @PathVariable UUID planId,
            @Valid @RequestBody PlanRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.updatePlan(planId, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Features
    // ------------------------------------------------------------------

    @GetMapping("/features")
    public List<FeatureResponse> listFeatures() {
        return subscriptionService.listFeatures();
    }

    @PostMapping("/features")
    @ResponseStatus(HttpStatus.CREATED)
    public FeatureResponse createFeature(
            @Valid @RequestBody FeatureRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.createFeature(request, principal.userId());
    }

    @PutMapping("/features/{featureId}")
    public FeatureResponse updateFeature(
            @PathVariable UUID featureId,
            @Valid @RequestBody FeatureRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.updateFeature(featureId, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Tenant subscriptions and usage
    // ------------------------------------------------------------------

    @GetMapping("/tenants/{tenantId}/subscription")
    public TenantSubscriptionResponse getTenantSubscription(@PathVariable UUID tenantId) {
        return subscriptionService.getTenantSubscription(tenantId);
    }

    @PostMapping("/tenants/{tenantId}/subscription")
    public TenantSubscriptionResponse assignSubscription(
            @PathVariable UUID tenantId,
            @Valid @RequestBody AssignSubscriptionRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.assignSubscription(tenantId, request, principal.userId());
    }

    @PostMapping("/tenants/{tenantId}/subscription/change")
    public TenantSubscriptionResponse changeTenantPlan(
            @PathVariable UUID tenantId,
            @Valid @RequestBody PlanChangeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return subscriptionService.changeTenantPlan(tenantId, request, principal.userId());
    }

    @GetMapping("/tenants/{tenantId}/subscription/history")
    public List<SubscriptionHistoryResponse> subscriptionHistory(@PathVariable UUID tenantId) {
        return subscriptionService.subscriptionHistory(tenantId);
    }

    @GetMapping("/tenants/{tenantId}/usage")
    public List<UsageResponse> getTenantUsage(@PathVariable UUID tenantId) {
        return subscriptionService.getTenantUsage(tenantId);
    }

    @GetMapping("/dashboard/billing")
    public Map<String, Object> billingSummary() {
        return subscriptionService.billingSummary();
    }
}
