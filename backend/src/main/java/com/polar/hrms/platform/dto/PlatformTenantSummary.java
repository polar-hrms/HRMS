package com.polar.hrms.platform.dto;

import java.time.Instant;
import java.util.UUID;

public record PlatformTenantSummary(
        UUID tenantId,
        String slug,
        String displayName,
        String businessEmail,
        short status,
        Instant createdAt,
        String planCode,
        String planStatus,
        Instant trialEndsAt,
        long trialDaysRemaining,
        String onboardingStatus
) {
    public PlatformTenantSummary(UUID tenantId, String slug, String displayName,
            String businessEmail, short status, Instant createdAt) {
        this(tenantId, slug, displayName, businessEmail, status, createdAt,
                null, null, null, 0, "NOT_STARTED");
    }
}
