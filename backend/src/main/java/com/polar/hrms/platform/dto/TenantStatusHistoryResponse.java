package com.polar.hrms.platform.dto;

import java.time.Instant;
import java.util.UUID;

public record TenantStatusHistoryResponse(
        UUID statusChangeId,
        UUID tenantId,
        Short fromStatus,
        short toStatus,
        String changedReason,
        UUID changedBy,
        Instant createdAt
) {
}
