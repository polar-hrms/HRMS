package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

public record LeaveApplyRequest(
        @NotNull(message = "Leave type is required")
        UUID leaveTypeId,
        @NotNull(message = "Start date is required")
        LocalDate startDate,
        @NotNull(message = "End date is required")
        LocalDate endDate,
        Boolean halfDay,
        String halfDaySide,
        String reason) {
}
