package com.polar.hrms.auth.dto;

public record MfaStatusResponse(
        boolean enabled,
        boolean pendingEnrollment
) {
}
