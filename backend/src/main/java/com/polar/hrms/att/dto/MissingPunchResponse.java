package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record MissingPunchResponse(
        UUID missingPunchId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate attendanceDate,
        Instant expectedCheckInAt,
        Instant expectedCheckOutAt,
        Instant actualCheckInAt,
        Instant actualCheckOutAt,
        Integer gapInMinutes,
        Integer gapOutMinutes,
        String punchStatus,
        Instant detectedAt,
        UUID regularizationRequestId,
        UUID resolvedBy,
        Instant resolvedAt) {
}
