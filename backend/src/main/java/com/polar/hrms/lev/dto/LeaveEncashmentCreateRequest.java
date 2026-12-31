package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaveEncashmentCreateRequest(
        @NotNull UUID employeeId,
        @NotNull UUID leaveTypeId,
        @NotNull @DecimalMin("0.50") BigDecimal daysRequested,
        Integer balanceYear,
        @Size(max = 1000) String remarks) {
}
