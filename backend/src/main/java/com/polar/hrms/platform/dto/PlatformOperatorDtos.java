package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PlatformOperatorDtos {

    private PlatformOperatorDtos() {
    }

    public record OperatorSummary(
            UUID id,
            String email,
            String displayName,
            String role,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreateOperatorRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            @Size(max = 254, message = "Email is too long")
            String email,
            @NotBlank(message = "Display name is required")
            @Size(max = 150, message = "Display name is too long")
            String displayName,
            @NotBlank(message = "Role is required")
            String role,
            @NotBlank(message = "Initial password is required")
            @Size(max = 72, message = "Password must be at most 72 characters")
            String initialPassword) {
    }

    public record UpdateOperatorRequest(
            String role,
            @Size(max = 150, message = "Display name is too long")
            String displayName) {
    }

    public record ResetOperatorPasswordRequest(
            @NotBlank(message = "New password is required")
            @Size(max = 72, message = "Password must be at most 72 characters")
            String newPassword) {
    }
}
