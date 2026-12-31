package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.dto.SubscriptionEnforcementDtos.SubscriptionRequestDecision;
import com.polar.hrms.platform.dto.SubscriptionEnforcementDtos.SubscriptionRequestResponse;
import com.polar.hrms.platform.service.SubscriptionRequestService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Task 2: platform Owner/Billing review queue for tenant subscription
 * requests. Activation happens after offline payment; no payment gateway.
 */
@RestController
@RequestMapping("/api/v1/platform/subscription-requests")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformSubscriptionRequestController {

    private final SubscriptionRequestService requestService;

    public PlatformSubscriptionRequestController(SubscriptionRequestService requestService) {
        this.requestService = requestService;
    }

    @GetMapping
    public List<SubscriptionRequestResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID tenantId) {
        return requestService.listPlatformRequests(status, tenantId);
    }

    @PostMapping("/{requestId}/approve")
    public SubscriptionRequestResponse approve(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) SubscriptionRequestDecision request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.approveRequest(
                requestId, request == null ? null : request.note(), principal.userId());
    }

    @PostMapping("/{requestId}/reject")
    public SubscriptionRequestResponse reject(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) SubscriptionRequestDecision request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.rejectRequest(
                requestId, request == null ? null : request.note(), principal.userId());
    }
}
