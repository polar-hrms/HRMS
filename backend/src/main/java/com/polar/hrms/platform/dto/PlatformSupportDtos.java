package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PlatformSupportDtos {

    private PlatformSupportDtos() {
    }

    public record AnnouncementRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 4000) String body,
            @Size(max = 40) String targetPlanCode,
            Short targetStatus,
            Instant scheduledAt,
            Boolean sendNow) {
    }

    public record AnnouncementDelivery(
            UUID deliveryId,
            UUID tenantId,
            String status,
            String errorMessage,
            Instant deliveredAt) {
    }

    public record AnnouncementResponse(
            UUID announcementId,
            String title,
            String body,
            String targetPlanCode,
            Short targetStatus,
            Instant scheduledAt,
            String status,
            Instant sentAt,
            Instant createdAt,
            List<AnnouncementDelivery> deliveries,
            String personalDataWarning) {
    }

    public record ContactLogRequest(
            UUID tenantId,
            @NotBlank String contactType,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 4000) String notes,
            Instant contactedAt) {
    }

    public record ContactLogResponse(
            UUID contactId,
            UUID tenantId,
            String contactType,
            String subject,
            String notes,
            Instant contactedAt,
            UUID createdBy,
            Instant createdAt,
            String personalDataWarning) {
    }

    public record SupportRequestCreate(
            UUID tenantId,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 4000) String description,
            String priority) {
    }

    public record SupportRequestUpdate(
            String priority,
            String status,
            String note) {
    }

    public record SupportRequestNote(
            UUID noteId,
            String note,
            boolean internal,
            UUID createdBy,
            Instant createdAt) {
    }

    public record SupportRequestResponse(
            UUID requestId,
            String referenceNumber,
            UUID tenantId,
            String subject,
            String description,
            String priority,
            String status,
            UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            List<SupportRequestNote> notes,
            String personalDataWarning) {
    }
}
