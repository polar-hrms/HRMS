package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Upcoming or ongoing leave request shown on the administration dashboard. */
public record UpcomingLeave(
        UUID leaveRequestId,
        UUID employeeId,
        String employeeName,
        String leaveTypeName,
        LocalDate startDate,
        LocalDate endDate,
        String status) {
}
