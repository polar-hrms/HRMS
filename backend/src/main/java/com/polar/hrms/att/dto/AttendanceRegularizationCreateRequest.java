package com.polar.hrms.att.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AttendanceRegularizationCreateRequest(
        @NotNull LocalDate attendanceDate,
        LocalDateTime requestedCheckIn,
        LocalDateTime requestedCheckOut,
        @NotBlank @Size(min = 5, max = 2000) String reason) {
}
