package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Server-side preview of a leave application. The frontend uses this instead
 * of counting weekdays or holidays locally, so the holiday calendar and shift
 * working days remain owned by the backend.
 */
public record LeaveRequestPreviewResponse(
        UUID leaveTypeId,
        LocalDate startDate,
        LocalDate endDate,
        boolean halfDay,
        String halfDaySide,
        BigDecimal totalDays,
        List<LocalDate> workingDates) {
}
