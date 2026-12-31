package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record ShiftAssignmentRequest(
        @NotNull(message = "Shift is required")
        UUID shiftId,

        @NotNull(message = "Effective from date is required")
        LocalDate effectiveFrom,

        LocalDate effectiveTo,

        @Size(max = 500, message = "Change reason supports up to 500 characters")
        String changeReason
) {
}
