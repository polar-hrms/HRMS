package com.polar.hrms.dashboard.dto;

/**
 * Each count is null when the caller may not read that section (API-003).
 * A null is never conflated with zero.
 */
public record PendingTeamApprovals(
        Long leaveRequests,
        Long regularizations) {
}
