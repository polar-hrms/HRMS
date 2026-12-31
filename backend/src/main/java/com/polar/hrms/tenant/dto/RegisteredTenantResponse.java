package com.polar.hrms.tenant.dto;

import java.util.UUID;

public record RegisteredTenantResponse(
        UUID tenantId,
        UUID tenantUserId,
        String slug,
        String tenantAdminEmail,
        String verificationEmailStatus
) {
}
