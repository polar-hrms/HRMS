package com.polar.hrms.lev.dto;

import java.util.List;
import java.util.UUID;

public record LeaveWorkflowResponse(
        UUID workflowId,
        UUID leavePolicyId,
        UUID workflowTemplateId,
        String workflowTemplateCode,
        int version,
        List<LeaveWorkflowStageResponse> stages) {
}
