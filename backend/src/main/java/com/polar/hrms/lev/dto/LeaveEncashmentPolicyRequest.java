package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaveEncashmentPolicyRequest(
        @NotNull UUID leaveTypeId,
        @NotNull @DecimalMin("0.01") @DecimalMax("100.00") BigDecimal maxEncashmentPercent,
        @NotNull @Min(0) @Max(120) Integer eligibilityMonths,
        @NotBlank String encashmentRate,
        BigDecimal customRateAmount,
        String financialYearApplicability,
        Boolean active) {
}
