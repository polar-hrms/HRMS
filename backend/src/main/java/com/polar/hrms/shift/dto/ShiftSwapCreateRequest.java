package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record ShiftSwapCreateRequest(
        @NotNull UUID targetEmployeeId,
        @NotNull LocalDate swapDate,
        @NotBlank @Size(max = 1000) String reason) {
}
