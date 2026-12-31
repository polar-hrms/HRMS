package com.polar.hrms.privacy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BreachDtos {

    private BreachDtos() {
    }

    public record CreateBreachRequest(
            @NotBlank @Size(max = 255) String title,
            @NotBlank @Size(max = 4000) String description,
            @NotBlank String category,
            @NotBlank String severity,
            Instant detectedAt,
            List<UUID> affectedTenantIds) {
    }

    public record UpdateBreachRequest(
            @NotBlank String status,
            @Size(max = 255) String title,
            @Size(max = 4000) String description,
            String category,
            String severity,
            @Size(max = 4000) String rootCause,
            @Size(max = 4000) String remediation,
            Boolean boardNotified,
            Boolean affectedNotified,
            Boolean certInReported,
            Boolean dpdpInitialNotified,
            Boolean dpdpDetailedReported,
            List<UUID> affectedTenantIds) {
    }

    public record BreachIncidentResponse(
            UUID incidentId,
            UUID tenantId,
            String scope,
            String referenceNumber,
            String title,
            String description,
            String category,
            String severity,
            String status,
            Instant detectedAt,
            Instant assessedAt,
            Instant containedAt,
            Instant notifiedBoardAt,
            Instant notifiedAffectedAt,
            Instant closedAt,
            Instant boardNotificationDeadline,
            Instant detailedReportDeadline,
            Instant certInDueAt,
            Instant certInReportedAt,
            Instant dpdpInitialNotifiedAt,
            Instant dpdpDetailedDueAt,
            Instant dpdpDetailedReportedAt,
            boolean boardNotificationOverdue,
            boolean certInOverdue,
            boolean dpdpDetailedOverdue,
            String rootCause,
            String remediation,
            List<UUID> affectedTenantIds,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record BreachTimelineEvent(
            Instant occurredAt,
            String event,
            String label) {
    }

    public record BreachEvidenceResponse(
            BreachIncidentResponse incident,
            java.util.List<BreachTimelineEvent> timeline,
            String legalNotice,
            Instant exportedAt) {
    }
}
