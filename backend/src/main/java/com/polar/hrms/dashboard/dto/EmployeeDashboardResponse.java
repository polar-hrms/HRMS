package com.polar.hrms.dashboard.dto;

import java.util.List;

public record EmployeeDashboardResponse(
        EmployeeProfile profile,
        TodayShift todayShift,
        TodayAttendance todayAttendance,
        MonthAttendanceSummary monthAttendance,
        List<LeaveBalanceSummary> leaveBalances,
        Long pendingLeaveRequests,
        List<RecentLeaveRequest> recentLeaveRequests) {
}
