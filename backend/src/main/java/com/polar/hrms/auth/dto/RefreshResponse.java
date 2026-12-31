package com.polar.hrms.auth.dto;

public record RefreshResponse(
        String accessToken,
        long expiresInSeconds
) {
}
