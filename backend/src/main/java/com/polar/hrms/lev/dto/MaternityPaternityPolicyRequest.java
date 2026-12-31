package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record MaternityPaternityPolicyRequest(
        @NotNull UUID leaveTypeId,
        @NotNull @Min(1) @Max(104) Integer maxWeeks,
        @NotNull @Min(0) @Max(120) Integer eligibilityMonths,
        @NotNull @DecimalMin("0.01") @DecimalMax("100.00") BigDecimal salaryPercent,
        Boolean requiresMedicalCertificate,
        @NotNull @Min(0) @Max(52) Integer preDeliveryWeeks,
        @NotNull @Min(0) @Max(52) Integer postDeliveryWeeks,
        Boolean active) {
}
