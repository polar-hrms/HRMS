package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class ShiftRosterDtos {

    private ShiftRosterDtos() {
    }

    public record BulkAssignRequest(
            @NotNull(message = "Shift is required") UUID shiftId,
            @NotNull(message = "Effective from date is required") LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @Size(max = 500) String changeReason,
            List<UUID> employeeIds,
            UUID departmentId,
            UUID workLocationId,
            UUID teamId) {
    }

    public record BulkAssignError(
            UUID employeeId,
            String employeeCode,
            String errorCode,
            String message) {
    }

    public record BulkAssignResponse(
            int requested,
            int applied,
            List<BulkAssignError> errors) {
    }

    public record RosterEntry(
            UUID employeeId,
            String employeeCode,
            String employeeName,
            UUID departmentId,
            String departmentName,
            UUID workLocationId,
            String workLocationName,
            LocalDate date,
            UUID shiftId,
            String shiftCode,
            String shiftName,
            LocalTime startTime,
            LocalTime endTime,
            boolean overnight,
            String source,
            String leaveTypeCode,
            String leaveTypeName,
            String holidayName) {
    }

    public record RosterResponse(
            LocalDate from,
            LocalDate to,
            int days,
            List<RosterEntry> entries) {
    }
}
