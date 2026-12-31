package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.List;

public record ManagerDashboardResponse(
        /** Tenant-local business date, present even when no section is permitted. */
        LocalDate today,
        TeamSummary team,
        TeamAttendanceToday teamAttendanceToday,
        PendingTeamApprovals pendingTeamApprovals,
        List<TeamLeaveCalendarEntry> teamLeaveCalendar) {
}
