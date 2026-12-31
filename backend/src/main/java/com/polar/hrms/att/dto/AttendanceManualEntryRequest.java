package com.polar.hrms.att.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public record AttendanceManualEntryRequest(
        @NotNull UUID employeeId,
        @NotNull LocalDate attendanceDate,
        @NotNull String status,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt,
        UUID checkInPunchTypeId,
        UUID checkOutPunchTypeId,
        @Size(max = 1000) String remarks) {
}
