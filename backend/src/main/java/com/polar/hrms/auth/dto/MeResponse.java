package com.polar.hrms.auth.dto;

import java.util.List;
import java.util.UUID;

public record MeResponse(
        UUID userId,
        UUID tenantId,
        String tenantSlug,
        String tenantDisplayName,
        String email,
        String fullName,
        List<String> roles,
        List<String> permissions,
        boolean emailVerified,
        boolean mfaEnabled
) {
}
