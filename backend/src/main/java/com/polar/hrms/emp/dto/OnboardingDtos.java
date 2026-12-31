package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * GAP-M4-04: onboarding template and per-employee checklist DTOs.
 */
public final class OnboardingDtos {

    private OnboardingDtos() {
    }

    public record TemplateItemRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 30) String category,
            @Size(max = 1000) String description,
            @Size(max = 200) String ownerName,
            @Size(max = 30) String defaultOwnerRole,
            @Min(0) @Max(365) Integer dueDaysOffset,
            Integer sortOrder,
            Boolean active) {
    }

    public record TemplateItemResponse(
            UUID itemId,
            String title,
            String category,
            String description,
            String ownerName,
            String defaultOwnerRole,
            int dueDaysOffset,
            int sortOrder,
            boolean active) {
    }

    public record TaskCreateRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 30) String category,
            @Size(max = 1000) String description,
            @Size(max = 200) String ownerName,
            UUID ownerUserId,
            LocalDate dueDate) {
    }

    public record TaskUpdateRequest(
            @NotBlank @Size(max = 30) String status,
            @Size(max = 1000) String remarks) {
    }

    public record TaskResponse(
            UUID taskId,
            UUID employeeId,
            UUID templateItemId,
            String title,
            String category,
            String description,
            String ownerName,
            UUID ownerUserId,
            LocalDate dueDate,
            String status,
            UUID completedBy,
            Instant completedAt,
            String remarks) {
    }

    public record OnboardingResponse(
            UUID employeeId,
            int total,
            int pending,
            int completed,
            int waived,
            List<TaskResponse> tasks) {
    }
}
