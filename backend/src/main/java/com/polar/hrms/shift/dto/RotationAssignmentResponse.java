package com.polar.hrms.shift.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record RotationAssignmentResponse(
        UUID rotationAssignmentId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        UUID rotationPatternId,
        String patternCode,
        String patternName,
        int patternOffset,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        String changeReason,
        Instant createdAt) {
}
