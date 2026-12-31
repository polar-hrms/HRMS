package com.polar.hrms.lev.dto;

import tools.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LeaveWorkflowStageRequest(
        @NotNull @Min(1) @Max(20) Integer stageOrder,
        @NotBlank @Size(max = 120) String stageName,
        @NotBlank @Size(max = 20) String approverType,
        JsonNode approverConfig,
        Boolean isMandatory,
        @Min(1) @Max(720) Integer escalationHours,
        Boolean autoApproveOnEscalation) {
}
