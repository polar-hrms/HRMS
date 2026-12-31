package com.polar.hrms.att.dto;

import java.time.LocalDate;

/**
 * Tenant-wide attendance totals for a date range. Self-service and
 * employee-scoped summaries stay on {@link AttendanceSummaryResponse}.
 */
public record AttendanceCompanySummaryResponse(
        LocalDate from,
        LocalDate to,
        long totalRecords,
        long present,
        long workFromHome,
        long halfDay,
        long absent,
        long onLeave,
        long notMarked,
        long late) {
}
