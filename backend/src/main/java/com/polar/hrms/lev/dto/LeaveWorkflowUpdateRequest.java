package com.polar.hrms.lev.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record LeaveWorkflowUpdateRequest(
        UUID workflowTemplateId,
        @NotEmpty @Size(max = 20) List<@Valid LeaveWorkflowStageRequest> stages) {
}
