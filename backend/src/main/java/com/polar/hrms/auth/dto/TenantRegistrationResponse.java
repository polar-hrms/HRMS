package com.polar.hrms.auth.dto;

import java.util.UUID;

public record TenantRegistrationResponse(
        UUID tenantId,
        String slug,
        String tenantAdminEmail,
        String verificationEmailStatus
) {
}
