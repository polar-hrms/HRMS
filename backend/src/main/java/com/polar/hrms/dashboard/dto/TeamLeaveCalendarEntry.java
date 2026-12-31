package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.UUID;

public record TeamLeaveCalendarEntry(
        UUID employeeId,
        String employeeCode,
        String employeeName,
        String leaveTypeCode,
        String leaveTypeName,
        LocalDate startDate,
        LocalDate endDate,
        boolean halfDay) {
}
