package com.polar.hrms.platform.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class TenantNotificationDtos {

    private TenantNotificationDtos() {
    }

    public record TenantNotificationTemplateRequest(
            @NotNull UUID sysTemplateId,
            @Size(max = 255) String subjectTemplate,
            String bodyTemplate,
            Boolean active) {
    }

    public record TenantNotificationTemplateResponse(
            UUID templateId,
            UUID sysTemplateId,
            String templateCode,
            String channel,
            String locale,
            String description,
            String platformSubjectTemplate,
            String platformBodyTemplate,
            String subjectTemplate,
            String bodyTemplate,
            boolean overridden,
            boolean active,
            Instant updatedAt) {
    }
}
