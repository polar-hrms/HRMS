package com.polar.hrms.security;

import com.polar.hrms.exception.ErrorResponse;
import com.polar.hrms.observability.CorrelationIdFilter;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.platform.service.TenantSubscriptionService.SubscriptionAccess;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Task 2: one central server-side gate for tenant subscription enforcement.
 *
 * <p>Every authenticated tenant request evaluates the live subscription row;
 * an expired TRIAL (or any non-ACTIVE subscription) gets
 * {@code 403 SUBSCRIPTION_REQUIRED} unless the path is explicitly allowed:
 * auth/account security, notifications, tenant announcements, privacy export
 * and erasure, and the tenant subscription/plans/request endpoints.</p>
 */
public class SubscriptionEnforcementFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/v1/";

    private static final List<String> ALLOWED_PREFIXES = List.of(
            "/api/v1/auth",
            "/api/v1/notifications",
            "/api/v1/privacy",
            "/api/v1/me/data-export",
            "/api/v1/tenant/subscription",
            "/api/v1/tenant/billing",
            "/api/v1/tenant/announcements");

    private final JsonMapper objectMapper;
    private final TenantAwareTransactionCallback transactionCallback;
    private final TenantSubscriptionService subscriptionService;

    public SubscriptionEnforcementFilter(
            JsonMapper objectMapper,
            TenantAwareTransactionCallback transactionCallback,
            TenantSubscriptionService subscriptionService) {
        this.objectMapper = objectMapper;
        this.transactionCallback = transactionCallback;
        this.subscriptionService = subscriptionService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith(API_PREFIX) || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser user)
                || user.tenantId() == null) {
            filterChain.doFilter(request, response);
            return;
        }
        UUID tenantId = user.tenantId();
        SubscriptionAccess access = transactionCallback.executeInTenant(tenantId, () -> {
            SubscriptionAccess evaluated = subscriptionService.evaluateAccess(tenantId);
            if (evaluated.pastDueNeedsRecord() || evaluated.scheduledChangeDue()
                    || (evaluated.locked() && evaluated.trialExpired() && evaluated.status() != null
                        && "TRIAL".equals(evaluated.status()))) {
                evaluated = subscriptionService.settleLifecycle(tenantId);
            }
            return evaluated;
        });
        if (access.locked() && !allowed(path)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(),
                    ErrorResponse.of(
                            "SUBSCRIPTION_REQUIRED",
                            "Your subscription is not active. Choose a paid plan or pay the outstanding invoice to continue.",
                            CorrelationIdFilter.currentRequestId()));
            return;
        }
        filterChain.doFilter(request, response);
    }

    static boolean allowed(String path) {
        for (String prefix : ALLOWED_PREFIXES) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        // Employee privacy export is part of the data-export right.
        return path.matches("^/api/v1/employees/[^/]+/data-export(/.*)?$");
    }
}
