package com.polar.hrms.dashboard.dto;

public record LeaveSummary(
        long pendingApprovals,
        long approvedThisMonth,
        long employeesOnLeaveToday) {
}
