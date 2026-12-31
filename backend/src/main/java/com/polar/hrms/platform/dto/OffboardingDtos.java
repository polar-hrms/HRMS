package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class OffboardingDtos {

    private OffboardingDtos() {
    }

    public record OffboardRequest(
            @NotBlank @Size(max = 500) String reason,
            @Min(1) @Max(365) Integer graceDays) {
    }

    public record TenantOffboardingResponse(
            UUID offboardingId,
            UUID tenantId,
            String status,
            String reason,
            int graceDays,
            LocalDate closeDate,
            Instant scheduledArchiveAt,
            Instant archivedAt,
            UUID archiveFileId,
            Instant purgedAt,
            UUID requestedBy,
            Instant createdAt) {
    }
}
