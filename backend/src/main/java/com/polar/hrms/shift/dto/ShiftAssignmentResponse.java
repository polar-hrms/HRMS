package com.polar.hrms.shift.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record ShiftAssignmentResponse(
        UUID shiftAssignmentId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        UUID shiftId,
        String shiftCode,
        String shiftName,
        LocalTime startTime,
        LocalTime endTime,
        boolean isOvernight,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        UUID assignedBy,
        String changeReason,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
