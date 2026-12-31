package com.polar.hrms.auth.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * GAP-M1-04: active refresh-token session shown in My Profile.
 */
public record AuthSessionResponse(
        UUID sessionId,
        String userAgent,
        String ipAddress,
        Instant issuedAt,
        Instant expiresAt,
        boolean current) {
}
