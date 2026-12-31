package com.polar.hrms.att.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record OvertimePolicyRequest(
        @NotBlank @Size(max = 150) String policyName,
        List<UUID> eligibilityEmploymentTypeIds,
        @NotNull @Min(1) @Max(1440) Integer dailyCapMinutes,
        @NotNull @Min(1) @Max(10080) Integer weeklyCapMinutes,
        @NotNull @Min(1) @Max(44640) Integer monthlyCapMinutes,
        @NotNull @Min(1) @Max(1440) Integer minimumOtMinutes,
        @NotNull @DecimalMin("1.00") BigDecimal weekdayMultiplier,
        @NotNull @DecimalMin("1.00") BigDecimal weekendMultiplier,
        @NotNull @DecimalMin("1.00") BigDecimal holidayMultiplier,
        Boolean approvalRequired,
        @NotNull LocalDate effectiveFrom) {
}
