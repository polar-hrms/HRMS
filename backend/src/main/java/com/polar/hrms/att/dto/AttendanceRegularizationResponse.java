package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AttendanceRegularizationResponse(
        UUID regularizationRequestId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate attendanceDate,
        Instant requestedCheckInAt,
        Instant requestedCheckOutAt,
        String status,
        String reason,
        UUID reviewedBy,
        Instant reviewedAt,
        String reviewRemarks,
        UUID attendanceId,
        Instant createdAt,
        Instant updatedAt) {
}
