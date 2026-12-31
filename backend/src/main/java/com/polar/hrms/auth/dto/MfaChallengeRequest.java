package com.polar.hrms.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MfaChallengeRequest(
        @NotBlank(message = "MFA challenge token is required")
        String challengeToken,
        @NotBlank(message = "Authenticator or recovery code is required")
        @Size(max = 64, message = "Code is too long")
        String code
) {
}
