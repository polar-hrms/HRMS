package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record RotationAssignmentRequest(
        @NotNull UUID employeeId,
        @NotNull UUID rotationPatternId,
        @Min(0) Integer patternOffset,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo,
        @Size(max = 500) String changeReason) {
}
