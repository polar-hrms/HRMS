package com.polar.hrms.att.dto;

import java.time.LocalDate;
import java.util.UUID;

public record AttendanceSummaryResponse(
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate from,
        LocalDate to,
        int totalDays,
        int expectedWorkingDays,
        int presentDays,
        int workFromHomeDays,
        int halfDays,
        int absentDays,
        int weeklyOffDays,
        int holidayDays,
        int onLeaveDays,
        int upcomingLeaveDays,
        int notMarkedDays,
        long totalWorkedMinutes,
        int lateCount,
        int earlyDepartureCount) {
}
