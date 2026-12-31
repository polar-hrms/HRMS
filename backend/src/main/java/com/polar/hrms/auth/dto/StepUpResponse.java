package com.polar.hrms.auth.dto;

public record StepUpResponse(
        String stepUpToken,
        long expiresInSeconds
) {
}
