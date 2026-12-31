package com.polar.hrms.lev.dto;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record LeaveWorkflowStageResponse(
        UUID stageId,
        int stageOrder,
        String stageName,
        String approverType,
        JsonNode approverConfig,
        boolean isMandatory,
        Integer escalationHours,
        boolean autoApproveOnEscalation) {
}
