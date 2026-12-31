package com.polar.hrms.dashboard.dto;

public record MonthAttendanceSummary(
        int year,
        int month,
        int presentDays,
        int halfDays,
        int absentDays,
        int onLeaveDays,
        int weeklyOffDays,
        int holidayDays,
        int notMarkedDays,
        long totalWorkedMinutes,
        int lateDays,
        int earlyDepartures) {
}
