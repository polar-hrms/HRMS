package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request and response shapes for subscription plans, features, tenant
 * subscriptions and metered usage.
 */
public final class PlatformSubscriptionDtos {

    private PlatformSubscriptionDtos() {
    }

    public record FeatureResponse(
            UUID featureId,
            String featureCode,
            String name,
            String description,
            Long defaultLimit,
            boolean metered,
            int sortOrder,
            boolean active) {
    }

    public record FeatureRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Feature code may contain letters, digits and underscores")
            @Size(max = 60) String featureCode,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 255) String description,
            Long defaultLimit,
            Boolean metered,
            Integer sortOrder,
            Boolean active) {
    }

    public record PlanFeatureResponse(
            String featureCode,
            String name,
            Long limitValue,
            boolean unlimited) {
    }

    public record PlanResponse(
            UUID planId,
            String code,
            String name,
            String description,
            BigDecimal monthlyPrice,
            BigDecimal annualPrice,
            String currencyCode,
            int trialDays,
            boolean publicPlan,
            int sortOrder,
            boolean active,
            List<PlanFeatureResponse> features) {
    }

    /**
     * {@code featureLimits} maps a feature code to a limit. A JSON {@code null}
     * value means unlimited; an absent key leaves the plan/feature untouched.
     */
    public record PlanRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Plan code may contain letters, digits and underscores")
            @Size(max = 40) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @DecimalMin(value = "0.0") BigDecimal monthlyPrice,
            @DecimalMin(value = "0.0") BigDecimal annualPrice,
            @Size(min = 3, max = 3) String currencyCode,
            @Min(0) Integer trialDays,
            Boolean publicPlan,
            Integer sortOrder,
            Boolean active,
            Map<String, Long> featureLimits) {
    }

    public record UsageResponse(
            String featureCode,
            String name,
            long currentValue,
            Long limitValue,
            Long remaining,
            boolean unlimited,
            LocalDate periodStart,
            LocalDate periodEnd) {
    }

    public record TenantSubscriptionResponse(
            UUID subscriptionId,
            UUID tenantId,
            String planCode,
            String planName,
            String status,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            Instant trialEndsAt,
            long trialDaysRemaining,
            List<UsageResponse> usage) {
    }

    public record PlanChangeRequest(
            @NotBlank @Size(max = 40) String planCode,
            @Size(max = 500) String reason,
            LocalDate endDate) {
    }

    public record SubscriptionHistoryResponse(
            UUID historyId,
            UUID tenantId,
            UUID subscriptionId,
            String fromPlanCode,
            String fromStatus,
            String toPlanCode,
            String toStatus,
            String reason,
            LocalDate effectiveDate,
            UUID changedBy,
            Instant createdAt) {
    }

    public record AssignSubscriptionRequest(
            @NotBlank @Size(max = 40) String planCode,
            @Pattern(regexp = "^(TRIAL|ACTIVE|PAST_DUE)$", message = "Unsupported subscription status")
            String status,
            LocalDate periodStart,
            @Min(1) @jakarta.validation.constraints.Max(3660) Integer periodDays,
            @Size(max = 500) String reason,
            Boolean resetUsage) {
    }
}
