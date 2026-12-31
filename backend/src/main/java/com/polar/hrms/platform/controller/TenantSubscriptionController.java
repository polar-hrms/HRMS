package com.polar.hrms.platform.controller;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.UsageResponse;
import com.polar.hrms.platform.dto.SubscriptionEnforcementDtos.SubscriptionRequestCreate;
import com.polar.hrms.platform.dto.SubscriptionEnforcementDtos.SubscriptionRequestResponse;
import com.polar.hrms.platform.dto.SubscriptionEnforcementDtos.SubscriptionStatusResponse;
import com.polar.hrms.platform.service.SubscriptionRequestService;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-facing subscription and usage. The tenant is always resolved from the
 * JWT principal, never from request input, and the read runs inside a
 * tenant-scoped transaction so the RLS policies on
 * {@code tenant_subscriptions} / {@code tenant_feature_usage} apply.
 */
@RestController
@RequestMapping("/api/v1/tenant")
public class TenantSubscriptionController {

    private final TenantSubscriptionService subscriptionService;
    private final SubscriptionRequestService requestService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public TenantSubscriptionController(
            TenantSubscriptionService subscriptionService,
            SubscriptionRequestService requestService,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.subscriptionService = subscriptionService;
        this.requestService = requestService;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    @GetMapping("/subscription")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public TenantSubscriptionResponse getSubscription(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(
                tenantId, () -> subscriptionService.getSubscription(tenantId));
    }

    @GetMapping("/usage")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<UsageResponse> getUsage(@AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(
                tenantId, () -> subscriptionService.getUsage(tenantId));
    }

    @GetMapping("/subscription/status")
    @PreAuthorize("isAuthenticated()")
    public SubscriptionStatusResponse getSubscriptionStatus(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return requestService.getStatus(tenantId);
    }

    @GetMapping("/subscription/plans")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<PlanResponse> listPaidPlans() {
        return requestService.listPaidPlans();
    }

    @GetMapping("/subscription/requests")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public List<SubscriptionRequestResponse> listRequests(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return requestService.listTenantRequests(tenantId);
    }

    @PostMapping("/subscription/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public SubscriptionRequestResponse createRequest(
            @Valid @RequestBody SubscriptionRequestCreate request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return requestService.createRequest(tenantId, principal.userId(), request);
    }
}
