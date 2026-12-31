package com.polar.hrms.platform.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request and response shapes for workflow templates and notification
 * templates.
 */
public final class PlatformWorkflowDtos {

    private PlatformWorkflowDtos() {
    }

    public record WorkflowStepRequest(
            @Min(1) int stepOrder,
            @NotBlank @Size(max = 120) String stepName,
            @NotBlank @Pattern(
                    regexp = "^(MANAGER|SKIP_LEVEL|HR|DESIGNATION|USER_GROUP)$",
                    message = "Unsupported approver type")
            String approverType,
            Map<String, Object> approverResolverConfig,
            Boolean mandatory,
            @Min(1) Integer escalationHours) {
    }

    public record WorkflowStepResponse(
            UUID stepId,
            int stepOrder,
            String stepName,
            String approverType,
            Map<String, Object> approverResolverConfig,
            boolean mandatory,
            Integer escalationHours,
            boolean active) {
    }

    public record WorkflowTemplateRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Template code may contain letters, digits and underscores")
            @Size(max = 80) String templateCode,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Pattern(
                    regexp = "^LEAVE_REQUEST$",
                    message = "Unsupported workflow entity type")
            String entityType,
            @Min(1) Integer version,
            @Size(max = 255) String description,
            Boolean defaultTemplate,
            Boolean active,
            @Valid List<WorkflowStepRequest> steps) {
    }

    public record WorkflowTemplateResponse(
            UUID templateId,
            String templateCode,
            String name,
            String entityType,
            int version,
            String description,
            boolean defaultTemplate,
            boolean active,
            List<WorkflowStepResponse> steps) {
    }

    public record NotificationTemplateRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Template code may contain letters, digits and underscores")
            @Size(max = 80) String templateCode,
            @NotBlank @Pattern(regexp = "^(EMAIL|SMS|PUSH|IN_APP)$", message = "Unsupported notification channel")
            String channel,
            @Size(max = 10) String locale,
            @Size(max = 255) String subjectTemplate,
            @NotBlank String bodyTemplate,
            @Size(max = 255) String description,
            Boolean active) {
    }

    public record NotificationTemplateResponse(
            UUID templateId,
            String templateCode,
            String channel,
            String locale,
            String subjectTemplate,
            String bodyTemplate,
            String description,
            boolean active) {
    }
}
