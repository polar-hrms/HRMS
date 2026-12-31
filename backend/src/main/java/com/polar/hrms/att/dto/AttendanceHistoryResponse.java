package com.polar.hrms.att.dto;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record AttendanceHistoryResponse(
        UUID attendanceHistoryId,
        String changeType,
        JsonNode oldValue,
        JsonNode newValue,
        Instant effectiveFrom,
        UUID changedBy,
        String changeReason) {
}
