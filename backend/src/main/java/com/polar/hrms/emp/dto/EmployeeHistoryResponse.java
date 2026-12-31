package com.polar.hrms.emp.dto;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

/**
 * Read-only history row. Old/new values are JSONB snapshots written at the time
 * of the change, so later master-data renames do not rewrite the timeline.
 */
public record EmployeeHistoryResponse(
        UUID employeeHistoryId,
        UUID employeeId,
        String changeType,
        JsonNode oldValue,
        JsonNode newValue,
        Instant effectiveFrom,
        UUID changedBy,
        String changeReason
) {
}
