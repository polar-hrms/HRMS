package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;

/**
 * One tenant-local day in the seven-day attendance trend (DASH-006). The
 * counts use the same definitions as {@code attendanceToday}, so the last point
 * of the trend reconciles with the headline numbers.
 */
public record AttendanceTrendPoint(
        LocalDate date,
        long present,
        long absent,
        long onLeave,
        long notMarked) {
}
