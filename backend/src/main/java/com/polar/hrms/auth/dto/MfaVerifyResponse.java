package com.polar.hrms.auth.dto;

import java.util.List;

public record MfaVerifyResponse(
        boolean enabled,
        List<String> recoveryCodes,
        String accessToken,
        List<String> roles
) {
}
