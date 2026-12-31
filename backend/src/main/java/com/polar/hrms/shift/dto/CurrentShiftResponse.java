package com.polar.hrms.shift.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Current-shift view used by "today's shift" and, from Phase 6, attendance.
 *
 * <p>{@code endsAtLocal} resolves the overnight case: when
 * {@code isOvernight} is true the end time belongs to the next calendar day,
 * so the value is the day after {@code asOfDate}. Consumers must not assume
 * that {@code endTime} is on the same date as {@code startTime}.</p>
 */
public record CurrentShiftResponse(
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
        LocalDate asOfDate,
        LocalDateTime endsAtLocal,
        boolean endsAtNextDay,
        boolean swapApplied,
        UUID swappedWithEmployeeId,
        String swappedWithName
) {
}
