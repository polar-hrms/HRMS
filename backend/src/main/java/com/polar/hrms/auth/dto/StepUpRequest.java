package com.polar.hrms.auth.dto;

import jakarta.validation.constraints.Size;

public record StepUpRequest(
        @Size(max = 64, message = "Code is too long")
        String code,
        @Size(max = 72, message = "Password is too long")
        String password
) {
}
