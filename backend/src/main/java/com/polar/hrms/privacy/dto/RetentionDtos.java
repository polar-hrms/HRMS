package com.polar.hrms.privacy.dto;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RetentionDtos {

    private RetentionDtos() {
    }

    public record RetentionCategoryUpdate(
            @NotNull(message = "Retention days is required")
            Integer retentionDays,
            String action,
            Boolean legalHold) {
    }

    public record RetentionPolicyUpdateRequest(
            @NotNull(message = "Categories are required")
            Map<String, RetentionCategoryUpdate> categories) {
    }

    public record RetentionCategoryResponse(
            String category,
            int platformMinimumDays,
            Integer tenantRetentionDays,
            int effectiveDays,
            String action,
            boolean legalHold,
            Instant updatedAt) {
    }

    public record RetentionJobRunResponse(
            UUID jobRunId,
            String jobName,
            String status,
            int processedCount,
            Instant startedAt,
            Instant finishedAt,
            String errorMessage) {
    }

    public record RetentionSettingsResponse(
            boolean dryRunDefault,
            List<RetentionCategoryResponse> categories,
            RetentionJobRunResponse lastRun) {
    }

    public record RetentionDryRunCategory(
            String category,
            String action,
            boolean held,
            int retentionDays,
            Instant cutoff,
            int candidateCount) {
    }

    public record RetentionDryRunResponse(
            Instant generatedAt,
            boolean dryRunDefault,
            int totalCandidates,
            List<RetentionDryRunCategory> categories) {
    }
}
