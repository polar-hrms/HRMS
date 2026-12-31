package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ShiftRequest(
        @NotBlank(message = "Shift code is required")
        @Size(max = 40, message = "Shift code supports up to 40 characters")
        @Pattern(
                regexp = "^[A-Za-z0-9-]{2,40}$",
                message = "Shift code may contain letters, digits, and hyphens only")
        String shiftCode,

        @NotBlank(message = "Shift name is required")
        @Size(max = 150, message = "Shift name supports up to 150 characters")
        String shiftName,

        @NotNull(message = "Start time is required")
        LocalTime startTime,

        @NotNull(message = "End time is required")
        LocalTime endTime,

        @Min(value = 0, message = "Break duration must be between 0 and 240 minutes")
        @Max(value = 240, message = "Break duration must be between 0 and 240 minutes")
        Integer breakDurationMinutes,

        @Min(value = 0, message = "Grace period must be between 0 and 120 minutes")
        @Max(value = 120, message = "Grace period must be between 0 and 120 minutes")
        Integer gracePeriodMinutes,

        @NotEmpty(message = "At least one working day is required")
        @Size(max = 7, message = "At most seven working days are allowed")
        List<@Min(1) @Max(7) Integer> workingDays,

        UUID applicableWorkLocationId,

        UUID applicableDepartmentId,

        @Size(max = 5000, message = "Description supports up to 5000 characters")
        String description,

        Boolean active
) {
}
