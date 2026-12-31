package com.polar.hrms.dashboard.dto;

import java.time.Instant;
import java.util.UUID;

public record RecentTenant(
        UUID tenantId,
        String slug,
        String displayName,
        short status,
        Instant createdAt) {
}
