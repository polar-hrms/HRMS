package com.polar.hrms.auth.dto;

public record MfaEnrollResponse(
        String secret,
        String otpauthUri,
        String issuer,
        String account
) {
}
