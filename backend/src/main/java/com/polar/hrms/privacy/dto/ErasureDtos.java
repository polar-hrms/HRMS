package com.polar.hrms.privacy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ErasureDtos {

    private ErasureDtos() {
    }

    public record CreateErasureRequest(
            @NotBlank(message = "Reason is required")
            @Size(max = 2000, message = "Reason must be at most 2000 characters")
            String reason,
            UUID employeeId) {
    }

    public record ErasureDecisionRequest(
            @Size(max = 2000, message = "Remarks must be at most 2000 characters")
            String remarks,
            Boolean legalHold,
            @Size(max = 500, message = "Legal hold reason must be at most 500 characters")
            String legalHoldReason) {
    }

    public record ErasureDecisionResponse(
            UUID decisionId,
            UUID actorUserId,
            String decision,
            String remarks,
            boolean legalHold,
            String legalHoldReason,
            Instant decidedAt) {
    }

    public record ErasureRequestResponse(
            UUID requestId,
            UUID employeeId,
            UUID requestedBy,
            boolean requestedForSelf,
            String reason,
            String status,
            boolean legalHold,
            String legalHoldReason,
            UUID reviewedBy,
            Instant reviewedAt,
            String decisionRemarks,
            UUID executedBy,
            Instant executedAt,
            JsonNode completionReport,
            Instant createdAt,
            List<ErasureDecisionResponse> decisions) {
    }

    public record ErasureDryRunResponse(
            UUID requestId,
            UUID employeeId,
            Map<String, Integer> anonymisationPlan,
            List<String> retainedExceptions) {
    }
}
