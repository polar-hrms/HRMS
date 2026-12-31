package com.polar.hrms.auth.dto;

import java.util.List;
import java.util.UUID;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        String email,
        boolean emailVerified,
        UUID tenantId,
        List<String> roles,
        boolean mfaRequired,
        String mfaChallengeToken,
        boolean mfaEnrollmentRequired
) {
}
