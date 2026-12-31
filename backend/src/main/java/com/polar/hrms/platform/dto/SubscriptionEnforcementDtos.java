package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Task 2: subscription trial enforcement and tenant plan request shapes.
 */
public final class SubscriptionEnforcementDtos {

    private SubscriptionEnforcementDtos() {
    }

    public record SubscriptionStatusResponse(
            boolean locked,
            String status,
            UUID subscriptionId,
            String planCode,
            String planName,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            Instant trialEndsAt,
            long trialDaysRemaining,
            boolean trialExpired,
            UUID scheduledPlanId,
            String scheduledPlanCode,
            String scheduledBillingCycle,
            LocalDate scheduledChangeEffectiveDate,
            boolean cancelAtPeriodEnd,
            String cancellationReason,
            Long subscriptionPricePaise,
            String dunningStage) {
    }

    public record SubscriptionRequestCreate(
            @NotBlank @Size(max = 40) String planCode,
            @Size(max = 500) String note) {
    }

    public record SubscriptionRequestDecision(
            @Size(max = 500) String note) {
    }

    public record SubscriptionRequestResponse(
            UUID requestId,
            UUID tenantId,
            String tenantName,
            String tenantSlug,
            String planCode,
            String planName,
            String status,
            String note,
            String decisionNote,
            UUID decidedBy,
            Instant decidedAt,
            UUID subscriptionId,
            UUID requestedBy,
            Instant createdAt) {
    }
}
