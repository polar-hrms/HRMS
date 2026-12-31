package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Read-only tenant administration dashboard. Sections the caller is not
 * permitted to read are {@code null}; permitted sections are always present
 * and use zeros or empty lists instead of failing on an empty tenant.
 */
public record AdminDashboardResponse(
        LocalDate today,
        String timezone,
        EmployeeTotals employees,
        SetupProgress setupProgress,
        Long newJoinersThisMonth,
        List<EmployeeTrendPoint> employeeTrend,
        List<DepartmentOverview> departmentOverview,
        AttendanceToday attendanceToday,
        List<AttendanceTrendPoint> attendanceTrend,
        LeaveSummary leave,
        List<LeaveByType> leaveByType,
        List<UpcomingLeave> upcomingLeaves,
        List<UpcomingHoliday> upcomingHolidays,
        Long pendingRegularizations,
        Long pendingOvertime,
        Long openMissingPunches,
        Long probationDue,
        Long openExits,
        List<RecentActivity> recentActivity) {
}
