package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record RotationSequenceItem(
        @NotNull UUID shiftId,
        @NotNull @Min(1) @Max(366) Integer daysCount) {
}
